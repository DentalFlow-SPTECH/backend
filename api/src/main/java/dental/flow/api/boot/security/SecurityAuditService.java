package dental.flow.api.boot.security;

import dental.flow.api.adapters.rest.out.persistence.entity.AuditEntity;
import dental.flow.api.adapters.rest.out.persistence.repository.AuditJpaRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;

/** Grava eventos de acesso na tabela auditoria (tabela "usuario", registro = usuário afetado). */
@Service
public class SecurityAuditService {
    public static final String LOGIN = "LOGIN";
    public static final String LOGIN_FAILED = "LOGIN_FALHOU";
    public static final String LOGIN_LOCKED = "LOGIN_BLOQUEADO";
    public static final String LOGOUT = "LOGOUT";
    public static final String PASSWORD_CHANGED = "SENHA_ALTERADA";
    public static final String TOKEN_REUSE = "TOKEN_REUSADO";
    public static final String USER_ENABLED = "USUARIO_ATIVADO";
    public static final String USER_DISABLED = "USUARIO_DESATIVADO";

    private static final Logger log = LoggerFactory.getLogger(SecurityAuditService.class);
    private final AuditJpaRepository audits;
    private final Clock clock;

    public SecurityAuditService(AuditJpaRepository audits, Clock clock) {
        this.audits = audits;
        this.clock = clock;
    }

    /**
     * @param affectedUserId usuário a quem o evento se refere
     * @param actorUserId    quem fez a ação (o próprio usuário, em login e senha)
     * @param detail         texto curto sem dado sensível, como o IP
     */
    public void record(String action, Long affectedUserId, Long actorUserId, String detail) {
        record("usuario", action, affectedUserId, actorUserId, detail);
    }

    public void recordMutation(String table, String action, Long recordId, Long actorUserId) {
        record(table, action, recordId, actorUserId, null);
    }

    private void record(String table, String action, Long recordId, Long actorUserId, String detail) {
        try {
            AuditEntity audit = new AuditEntity();
            audit.setTableName(table);
            audit.setRecordId(recordId);
            audit.setAction(action);
            audit.setNewValue(detail);
            audit.setUserId(actorUserId);
            audit.setOccurredAt(LocalDateTime.now(clock));
            audits.save(audit);
        } catch (RuntimeException exception) {
            // Falha ao auditar não pode derrubar o login; fica registrada no log.
            log.error("Não foi possível gravar a auditoria {} em {}:{}", action, table, recordId, exception);
        }
    }
}
