package com.devfalco.nummia.household;

import java.util.UUID;

/**
 * Filtro "de quem é" na conta família: todos ({@code ALL}), o que é da casa ({@code SHARED}, sem
 * pessoa definida) ou uma pessoa (o id dela). O Spring converte o parâmetro da URL com {@link #of}.
 *
 * @param id pessoa filtrada; nunca é null, para as consultas não receberem parâmetro sem tipo
 */
public record PersonFilter(UUID id) {

    /** Valor usado nas requisições para "da casa". */
    public static final String SHARED_VALUE = "SHARED";

    public static final PersonFilter ALL = new PersonFilter(new UUID(0, 0));
    public static final PersonFilter SHARED = new PersonFilter(new UUID(0, 1));

    public static PersonFilter of(String value) {
        if (value == null || value.isBlank() || "ALL".equalsIgnoreCase(value.trim())) return ALL;
        if (SHARED_VALUE.equalsIgnoreCase(value.trim())) return SHARED;
        return new PersonFilter(UUID.fromString(value.trim()));
    }

    public boolean all() {
        return equals(ALL);
    }

    public boolean shared() {
        return equals(SHARED);
    }

    /** Se um item desta pessoa (null = da casa) passa no filtro. */
    public boolean matches(UUID personId) {
        return all() || (shared() ? personId == null : id.equals(personId));
    }
}
