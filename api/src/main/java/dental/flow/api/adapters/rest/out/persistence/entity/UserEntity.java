package dental.flow.api.adapters.rest.out.persistence.entity;

import jakarta.persistence.*;
import dental.flow.api.domain.user.Permission;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Entity
@Table(name = "usuario")
public class UserEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_usuario")
    private Long id;

    @Column(name = "nome", nullable = false, length = 100)
    private String name;

    @Column(name = "login", nullable = false, length = 50, unique = true)
    private String login;

    @Column(name = "senha_hash", nullable = false)
    private String password;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "id_clinica", nullable = false)
    private ClinicEntity clinic;

    @Column(name = "id_dentista", unique = true)
    private Long dentistId;

    @Column(name = "nivel_acesso", nullable = false, length = 20)
    private String accessLevel;

    @Column(name = "ativo")
    private Boolean active;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "permissao_usuario", joinColumns = @JoinColumn(name = "id_usuario"))
    @MapKeyColumn(name = "permissao", length = 48)
    @MapKeyEnumerated(EnumType.STRING)
    @Column(name = "concedida", nullable = false)
    private Map<Permission, Boolean> permissionOverrides = new HashMap<>();

    @OneToMany(mappedBy = "user")
    private List<AppointmentEntity> appointments = new ArrayList<>();

    public UserEntity() {
    }

    public UserEntity(String name, String login, String password, Long clinicId, String accessLevel, Boolean active) {
        this(name, login, password, clinicId, null, accessLevel, active);
    }

    public UserEntity(String name, String login, String password, Long clinicId, Long dentistId,
                      String accessLevel, Boolean active) {
        this.name = name;
        this.login = login;
        this.password = password;
        this.setClinicId(clinicId);
        this.setDentistId(dentistId);
        this.accessLevel = accessLevel.trim().toUpperCase(Locale.ROOT);
        this.active = active == null ? true : active;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getLogin() {
        return login;
    }

    public void setLogin(String login) {
        this.login = login;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public Long getClinicId() {
        return clinic != null ? clinic.getId() : null;
    }

    public void setClinicId(Long clinicId) {
        if (clinicId == null) {
            this.clinic = null;
            return;
        }
        if (this.clinic == null) {
            this.clinic = new ClinicEntity();
        }
        this.clinic.setId(clinicId);
    }

    public ClinicEntity getClinic() {
        return clinic;
    }

    public void setClinic(ClinicEntity clinic) {
        this.clinic = clinic;
    }

    public Long getDentistId() {
        return dentistId;
    }

    public void setDentistId(Long dentistId) {
        this.dentistId = dentistId;
    }

    public String getAccessLevel() {
        return accessLevel;
    }

    public void setAccessLevel(String accessLevel) {
        this.accessLevel = accessLevel;
    }

    public Boolean getActive() {
        return active;
    }

    public void setActive(Boolean active) {
        this.active = active;
    }

    public Map<Permission, Boolean> getPermissionOverrides() {
        return Map.copyOf(permissionOverrides);
    }

    public void replacePermissionOverrides(Map<Permission, Boolean> overrides) {
        permissionOverrides.clear();
        permissionOverrides.putAll(overrides);
    }

    public List<AppointmentEntity> getAppointments() {
        return appointments;
    }

    public void setAppointments(List<AppointmentEntity> appointments) {
        this.appointments = appointments;
    }
}
