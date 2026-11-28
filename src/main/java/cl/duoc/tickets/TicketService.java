package cl.duoc.tickets;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class TicketService {
    private static final RowMapper<Ticket> ROW = (rs, index) -> new Ticket(
            rs.getObject("id", UUID.class), rs.getString("owner_id"), rs.getString("event_id"),
            rs.getString("holder"), rs.getString("seat"), Ticket.Estado.valueOf(rs.getString("status")),
            rs.getLong("price"), rs.getLong("revision"), rs.getObject("uploaded_revision", Long.class));
    private final JdbcTemplate db;
    private final TicketStorage storage;
    private final ObjectMapper json;

    TicketService(JdbcTemplate db, TicketStorage storage, ObjectMapper json) {
        this.db = db;
        this.storage = storage;
        this.json = json;
    }

    @Transactional
    public Ticket create(String owner, Ticket.Datos d) {
        UUID id = UUID.randomUUID();
        try {
            db.update("""
                    INSERT INTO tickets(id, owner_id, event_id, holder, seat, status, price, revision)
                    VALUES (?, ?, ?, ?, ?, ?, ?, 1)
                    """, id, owner, d.evento(), d.titular(), d.asiento(), d.estado().name(), d.precioClp());
        } catch (DuplicateKeyException e) {
            throw occupied();
        }
        return lock(id);
    }

    @Transactional
    public Ticket update(UUID id, String caller, boolean admin, Ticket.Cambios d) {
        Ticket current = lock(id);
        canAccess(current, caller, admin);
        if (current.estado() == Ticket.Estado.VENDIDO && d.estado() == Ticket.Estado.RESERVADO) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El ticket ya fue vendido");
        }
        try {
            db.update("""
                    UPDATE tickets SET holder=?, seat=?, status=?, price=?, revision=revision+1 WHERE id=?
                    """, d.titular(), d.asiento(), d.estado().name(), d.precioClp(), id);
        } catch (DuplicateKeyException e) {
            throw occupied();
        }
        return lock(id);
    }

    @Transactional(rollbackFor = IOException.class)
    public Ticket upload(UUID id, String caller, boolean admin) throws IOException {
        Ticket ticket = lock(id);
        canAccess(ticket, caller, admin);
        db.update("UPDATE tickets SET uploaded_revision=revision WHERE id=?", id);
        Ticket uploaded = lock(id);
        storage.put(id, json.writeValueAsBytes(uploaded));
        return uploaded;
    }

    @Transactional
    public void delete(UUID id, String caller, boolean admin) {
        Ticket ticket = lock(id);
        canAccess(ticket, caller, admin);
        storage.delete(id);
        db.update("DELETE FROM tickets WHERE id=?", id);
    }

    @Transactional
    public byte[] download(String user, String event) throws IOException {
        String filter = user == null ? "event_id" : "owner_id";
        var tickets = db.query("SELECT * FROM tickets WHERE " + filter
                + "=? AND uploaded_revision=revision ORDER BY id LIMIT 101 FOR UPDATE",
                ROW, user == null ? event : user);
        if (tickets.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Sin tickets vigentes en S3");
        }
        if (tickets.size() > 100) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La descarga admite hasta 100 tickets");
        }

        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes)) {
            for (Ticket ticket : tickets) {
                zip.putNextEntry(new ZipEntry(ticket.id() + ".json"));
                zip.write(storage.get(ticket.id()));
                zip.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    public Estadisticas stats(String event) {
        return db.queryForObject("""
                SELECT COUNT(*) AS total,
                       COUNT(CASE WHEN status='RESERVADO' THEN 1 END) AS reserved,
                       COUNT(CASE WHEN status='VENDIDO' THEN 1 END) AS sold,
                       COALESCE(SUM(CASE WHEN status='VENDIDO' THEN price ELSE 0 END), 0) AS revenue
                FROM tickets WHERE event_id=?
                """, (rs, i) -> new Estadisticas(event, rs.getLong("total"), rs.getLong("reserved"),
                        rs.getLong("sold"), rs.getLong("revenue")), event);
    }

    private Ticket lock(UUID id) {
        return db.query("SELECT * FROM tickets WHERE id=? FOR UPDATE", ROW, id).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ticket no encontrado"));
    }

    private void canAccess(Ticket ticket, String caller, boolean admin) {
        if (!admin && !ticket.usuario().equals(caller)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Ticket de otro usuario");
        }
    }

    private ResponseStatusException occupied() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "Asiento ocupado para este evento");
    }

    record Estadisticas(String evento, long totalTickets, long reservas, long ventas, long ingresosClp) {}
}

