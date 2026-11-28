package com.fidegresa.common;

import java.util.List;
import java.util.Optional;

/** Planes de suscripción (precios en soles al mes): mismo catálogo que muestra la landing y el panel. */
public final class Plans {
    /** Sin tope de locales (Avanza). */
    public static final int UNLIMITED = Integer.MAX_VALUE;

    /** locationsLabel: cómo se describe el límite de locales en la landing y en los mensajes. */
    public record Plan(String id, String name, int price, int maxLocations, String locationsLabel) {
        public boolean unlimited() {
            return maxLocations == UNLIMITED;
        }
    }

    public static final List<Plan> ALL = List.of(
            new Plan("emprende", "Emprende", 29, 1, "1 sucursal"),
            new Plan("crece", "Crece", 49, 2, "2 sucursales, ampliables"),
            new Plan("avanza", "Avanza", 99, UNLIMITED, "Varias sucursales"));

    private Plans() {
    }

    public static Optional<Plan> find(String idOrName) {
        String key = String.valueOf(idOrName).trim().toLowerCase();
        return ALL.stream().filter(plan -> plan.id().equals(key) || plan.name().toLowerCase().equals(key)).findFirst();
    }

    public static Plan of(String id) {
        return find(id).orElse(ALL.get(0));
    }
}
