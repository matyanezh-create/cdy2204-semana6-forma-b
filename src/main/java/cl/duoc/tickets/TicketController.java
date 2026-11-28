package cl.duoc.tickets;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
class TicketController {
    private final TicketService tickets;

    TicketController(TicketService tickets) {
        this.tickets = tickets;
    }

    @PostMapping("/tickets")
    @ResponseStatus(HttpStatus.CREATED)
    Ticket generate(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Ticket.Datos data) {
        return tickets.create(jwt.getSubject(), data);
    }

    @PutMapping("/tickets/{id}/archivo")
    Ticket upload(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) throws IOException {
        return tickets.upload(id, jwt.getSubject(), admin(jwt));
    }

    @GetMapping("/tickets/descarga/usuarios/{usuario}")
    ResponseEntity<byte[]> userDownload(@PathVariable String usuario, @AuthenticationPrincipal Jwt jwt)
            throws IOException {
        String owner = usuario.equals("me") ? jwt.getSubject() : usuario;
        if (!jwt.getSubject().equals(owner) && !admin(jwt)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return archive(tickets.download(owner, null));
    }

    @GetMapping("/tickets/descarga/eventos/{evento}")
    ResponseEntity<byte[]> eventDownload(@PathVariable @Pattern(regexp = "[a-z0-9-]{1,64}") String evento,
                                         @AuthenticationPrincipal Jwt jwt) throws IOException {
        requireAdmin(jwt);
        return archive(tickets.download(null, evento));
    }

    @PutMapping("/tickets/{id}")
    Ticket update(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt,
                  @Valid @RequestBody Ticket.Cambios changes) {
        return tickets.update(id, jwt.getSubject(), admin(jwt), changes);
    }

    @DeleteMapping("/tickets/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        tickets.delete(id, jwt.getSubject(), admin(jwt));
    }

    @GetMapping("/eventos/{evento}/estadisticas")
    TicketService.Estadisticas stats(@PathVariable @Pattern(regexp = "[a-z0-9-]{1,64}") String evento,
                                      @AuthenticationPrincipal Jwt jwt) {
        requireAdmin(jwt);
        return tickets.stats(evento);
    }

    private ResponseEntity<byte[]> archive(byte[] bytes) {
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("application/zip"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=tickets.zip")
                .cacheControl(org.springframework.http.CacheControl.noStore()).body(bytes);
    }

    private boolean admin(Jwt jwt) {
        List<String> roles = jwt.getClaimAsStringList("roles");
        return roles != null && roles.contains("Tickets.Admin");
    }

    private void requireAdmin(Jwt jwt) {
        if (!admin(jwt)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
    }
}

