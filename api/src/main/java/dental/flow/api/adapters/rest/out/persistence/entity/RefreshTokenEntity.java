package dental.flow.api.adapters.rest.out.persistence.entity;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/** Token de renovação da sessão; guarda só o hash SHA-256 (tabela criada pela migração V2). */
@Entity
@Table(name = "refresh_token")
public class RefreshTokenEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_refresh_token")
    private Long id;
    @Column(name = "id_usuario", nullable = false)
    private Long userId;
    @Column(name = "token_hash", nullable = false, length = 64, columnDefinition = "char(64)")
    private String tokenHash;
    @Column(name = "expira_em", nullable = false)
    private LocalDateTime expiresAt;
    @Column(name = "criado_em", nullable = false)
    private LocalDateTime createdAt;
    @Column(name = "revogado_em")
    private LocalDateTime revokedAt;
    @Column(name = "rotacionado", nullable = false)
    private boolean rotated;

    public RefreshTokenEntity() {
    }

    public RefreshTokenEntity(Long userId, String tokenHash, LocalDateTime createdAt, LocalDateTime expiresAt) {
        this.userId = userId;
        this.tokenHash = tokenHash;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public String getTokenHash() {
        return tokenHash;
    }

    public LocalDateTime getExpiresAt() {
        return expiresAt;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getRevokedAt() {
        return revokedAt;
    }

    public void setRevokedAt(LocalDateTime revokedAt) {
        this.revokedAt = revokedAt;
    }

    public boolean isRotated() {
        return rotated;
    }

    public void markRotated(LocalDateTime now) {
        rotated = true;
        revokedAt = now;
    }
}
