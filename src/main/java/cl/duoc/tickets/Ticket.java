package cl.duoc.tickets;

import jakarta.validation.constraints.*;
import java.util.UUID;

record Ticket(UUID id, String usuario, String evento, String titular, String asiento,
              Estado estado, long precioClp, long revision, Long revisionSubida) {
    enum Estado { RESERVADO, VENDIDO }

    record Datos(
            @NotBlank @Pattern(regexp = "[a-z0-9-]{1,64}") String evento,
            @NotBlank @Size(max = 120) String titular,
            @NotBlank @Pattern(regexp = "[A-Z0-9-]{1,32}") String asiento,
            @NotNull Estado estado,
            @NotNull @Min(1) @Max(1000000000) Long precioClp) {}

    record Cambios(
            @NotBlank @Size(max = 120) String titular,
            @NotBlank @Pattern(regexp = "[A-Z0-9-]{1,32}") String asiento,
            @NotNull Estado estado,
            @NotNull @Min(1) @Max(1000000000) Long precioClp) {}
}

