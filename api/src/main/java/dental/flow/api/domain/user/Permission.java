package dental.flow.api.domain.user;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public enum Permission {
    PATIENT_READ,
    PATIENT_CREATE(PATIENT_READ),
    PATIENT_EDIT(PATIENT_READ),
    PATIENT_STATUS(PATIENT_READ),
    PATIENT_PAYMENTS(PATIENT_READ),
    AGENDA_READ(PATIENT_READ),
    APPOINTMENT_CREATE(AGENDA_READ),
    APPOINTMENT_EDIT(AGENDA_READ),
    APPOINTMENT_STATUS(AGENDA_READ),
    APPOINTMENT_CANCEL(AGENDA_READ),
    APPOINTMENT_MISSED(AGENDA_READ),
    DASHBOARD_READ(PATIENT_READ),
    CLINIC_READ,
    CLINIC_EDIT(CLINIC_READ),
    DENTIST_CREATE(CLINIC_READ),
    DENTIST_EDIT(CLINIC_READ),
    PROCEDURE_CREATE(CLINIC_READ),
    PROCEDURE_EDIT(CLINIC_READ),
    INVENTORY_READ,
    INVENTORY_CREATE(INVENTORY_READ),
    INVENTORY_EDIT(INVENTORY_READ),
    INVENTORY_MOVEMENT(INVENTORY_READ),
    MAP_READ(true),
    MAP_CREATE(true, MAP_READ, AGENDA_READ),
    MAP_EDIT(true, MAP_READ, PATIENT_READ),
    MAP_CLOSE(true, MAP_READ),
    CLAIM_READ,
    CLAIM_CREATE(CLAIM_READ),
    CLAIM_UPDATE(CLAIM_READ);

    private final boolean needsDentist;
    private final List<Permission> requires;

    Permission(Permission... requires) {
        this(false, requires);
    }

    Permission(boolean needsDentist, Permission... requires) {
        this.needsDentist = needsDentist;
        this.requires = List.of(requires);
    }

    public List<Permission> requires() {
        return requires;
    }

    public static EnumSet<Permission> available(boolean linkedToDentist) {
        var available = EnumSet.allOf(Permission.class);
        if (!linkedToDentist) {
            available.removeIf(permission -> permission.needsDentist);
        }
        return available;
    }

    public static EnumSet<Permission> defaults(String accessLevel, boolean linkedToDentist) {
        return switch (accessLevel) {
            case "DENTISTA" -> available(linkedToDentist);
            case "RECEPCIONISTA" -> EnumSet.of(PATIENT_READ, PATIENT_CREATE, PATIENT_EDIT, PATIENT_STATUS,
                    AGENDA_READ, APPOINTMENT_CREATE, APPOINTMENT_EDIT, APPOINTMENT_STATUS, APPOINTMENT_CANCEL, APPOINTMENT_MISSED);
            default -> EnumSet.noneOf(Permission.class);
        };
    }

    public static Set<Permission> effective(String accessLevel, boolean linkedToDentist, Map<Permission, Boolean> overrides) {
        if ("ADMIN".equals(accessLevel)) {
            return Set.of();
        }
        var selected = defaults(accessLevel, linkedToDentist);
        overrides.forEach((permission, granted) -> {
            if (granted) {
                selected.add(permission);
            } else {
                selected.remove(permission);
            }
        });
        selected.retainAll(available(linkedToDentist));
        var effective = selected.clone();
        effective.removeIf(permission -> !permission.satisfiesRequirements(selected));
        return effective;
    }

    public boolean satisfiesRequirements(Set<Permission> permissions) {
        return requires.stream().allMatch(required -> permissions.contains(required) && required.satisfiesRequirements(permissions));
    }
}
