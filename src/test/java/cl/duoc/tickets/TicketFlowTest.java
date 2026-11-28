package cl.duoc.tickets;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@SpringBootTest(properties = "TICKETS_DB_URL=jdbc:h2:mem:tests;DB_CLOSE_DELAY=-1")
@AutoConfigureMockMvc
class TicketFlowTest {
    @Autowired MockMvc api;
    @Autowired ObjectMapper json;
    @MockitoBean JwtDecoder decoder;
    @MockitoBean TicketStorage storage;

    @Test
    void requiresBearerScopeAndAdministrativeRole() throws Exception {
        String path = "/api/eventos/festival/estadisticas";
        api.perform(get(path)).andExpect(status().isUnauthorized());
        api.perform(get(path).with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_other"))))
                .andExpect(status().isForbidden());
        api.perform(get(path).with(user("normal", false))).andExpect(status().isForbidden());
        api.perform(get(path).with(user("admin", true))).andExpect(status().isOk());
    }

    @Test
    void reservesUploadsDownloadsSellsAndDeletes() throws Exception {
        var objects = new ConcurrentHashMap<UUID, byte[]>();
        doAnswer(i -> { objects.put(i.getArgument(0), i.getArgument(1)); return null; })
                .when(storage).put(any(), any());
        when(storage.get(any())).thenAnswer(i -> objects.get(i.getArgument(0)));
        doAnswer(i -> { objects.remove(i.getArgument(0)); return null; }).when(storage).delete(any());

        var owner = user("comprador", false);
        var admin = user("admin", true);
        String body = """
                {"evento":"s6-evento","titular":"Cliente","asiento":"A-01","estado":"RESERVADO","precioClp":18000}
                """;
        String response = api.perform(post("/api/tickets").with(owner)
                        .contentType("application/json").content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(json.readTree(response).get("id").asText());
        String ticket = "/api/tickets/" + id;
        String userZip = "/api/tickets/descarga/usuarios/me";
        String eventZip = "/api/tickets/descarga/eventos/s6-evento";
        String stats = "/api/eventos/s6-evento/estadisticas";
        api.perform(post("/api/tickets").with(owner).contentType("application/json").content(body))
                .andExpect(status().isConflict());
        api.perform(get(stats).with(admin)).andExpect(jsonPath("$.reservas").value(1));
        api.perform(get(userZip).with(owner)).andExpect(status().isNotFound());
        api.perform(put(ticket + "/archivo").with(user("otro", false))).andExpect(status().isForbidden());
        api.perform(put(ticket + "/archivo").with(owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.revisionSubida").value(1));
        byte[] archive = api.perform(get(userZip).with(owner)).andExpect(status().isOk())
                .andExpect(content().contentType("application/zip")).andReturn().getResponse().getContentAsByteArray();
        try (var zip = new ZipInputStream(new ByteArrayInputStream(archive))) {
            org.assertj.core.api.Assertions.assertThat(zip.getNextEntry().getName()).isEqualTo(id + ".json");
            org.assertj.core.api.Assertions.assertThat(json.readTree(zip.readAllBytes()).get("estado").asText())
                    .isEqualTo("RESERVADO");
        }
        api.perform(get(eventZip).with(admin)).andExpect(status().isOk());
        api.perform(get(eventZip).with(owner)).andExpect(status().isForbidden());
        api.perform(put(ticket).with(owner).contentType("application/json").content("""
                {"titular":"Cliente Nuevo","asiento":"A-01","estado":"VENDIDO","precioClp":20000}
                """)).andExpect(status().isOk()).andExpect(jsonPath("$.revision").value(2));
        api.perform(get(userZip).with(owner)).andExpect(status().isNotFound());
        api.perform(put(ticket + "/archivo").with(owner)).andExpect(jsonPath("$.revisionSubida").value(2));
        api.perform(get(stats).with(admin))
                .andExpect(jsonPath("$.ventas").value(1)).andExpect(jsonPath("$.ingresosClp").value(20000));
        api.perform(delete(ticket).with(owner)).andExpect(status().isNoContent());
        api.perform(get(eventZip).with(admin)).andExpect(status().isNotFound());
        api.perform(get(stats).with(admin)).andExpect(jsonPath("$.totalTickets").value(0));
        verify(storage, times(2)).put(eq(id), any());
        verify(storage).delete(id);
    }

    private RequestPostProcessor user(String subject, boolean admin) {
        return jwt().jwt(token -> {
            token.subject(subject);
            if (admin) {
                token.claim("roles", List.of("Tickets.Admin"));
            }
        }).authorities(new SimpleGrantedAuthority("SCOPE_Tickets.Access"));
    }
}

