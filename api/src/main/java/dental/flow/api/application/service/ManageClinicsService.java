package dental.flow.api.application.service;

import dental.flow.api.adapters.rest.in.controller.dto.response.ClinicResponseDTO;
import dental.flow.api.adapters.rest.out.persistence.repository.ClinicMembershipRepository;
import dental.flow.api.adapters.rest.out.persistence.repository.ClinicMembershipRepository.Member;
import dental.flow.api.adapters.rest.out.persistence.repository.DentistJpaRepository;
import dental.flow.api.adapters.rest.out.persistence.repository.UserJpaRepository;
import dental.flow.api.application.command.RegisterClinicCommand;
import dental.flow.api.boot.exception.BusinessException;
import dental.flow.api.boot.exception.Failures;
import dental.flow.api.boot.exception.NotFoundException;
import dental.flow.api.boot.security.DentalFlowUserPrincipal;
import dental.flow.api.boot.security.SecurityAuditService;
import dental.flow.api.domain.user.ClinicMembership;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class ManageClinicsService {
    private static final int PAGE_SIZE = 20;
    private final RegisterClinicService clinics;
    private final ClinicMembershipRepository memberships;
    private final UserJpaRepository users;
    private final DentistJpaRepository dentists;
    private final SecurityAuditService audit;

    public ManageClinicsService(RegisterClinicService clinics, ClinicMembershipRepository memberships,
                                UserJpaRepository users, DentistJpaRepository dentists, SecurityAuditService audit) {
        this.clinics = clinics;
        this.memberships = memberships;
        this.users = users;
        this.dentists = dentists;
        this.audit = audit;
    }

    @Transactional
    public ClinicResponseDTO create(DentalFlowUserPrincipal actor, RegisterClinicCommand command) {
        ownedClinics(actor);
        var saved = clinics.register(command);
        memberships.addOwner(actor.userId(), saved.id());
        return saved;
    }

    public Members list(DentalFlowUserPrincipal actor, Long clinicId, String search, int offset) {
        var owned = requireOwner(actor, clinicId);
        if (offset < 0 || search.length() > 100) {
            throw new BusinessException(Failures.BUSINESS_FAILURE, "Informe uma busca válida.");
        }
        List<Member> members = memberships.candidates(owned, clinicId, search.strip(), offset);
        return new Members(members.stream().limit(PAGE_SIZE).toList(), members.size() > PAGE_SIZE);
    }

    @Transactional
    public void grant(DentalFlowUserPrincipal actor, Long clinicId, Long userId, Long dentistId) {
        var owned = requireOwner(actor, clinicId);
        var user = users.findLockedById(userId).filter(found -> owned.contains(found.getClinicId())
                        && List.of("DENTISTA", "RECEPCIONISTA").contains(found.getAccessLevel()))
                .orElseThrow(() -> new NotFoundException(Failures.NOT_FOUND, "Acesso não encontrado nas clínicas que você administra."));
        if (clinicId.equals(user.getClinicId()) || actor.userId().equals(userId)) {
            throw new BusinessException(Failures.BUSINESS_FAILURE, "Edite a conta na clínica de origem.");
        }
        if (dentistId != null) {
            if (!"DENTISTA".equals(user.getAccessLevel()) || dentists.findByIdAndClinic_Id(dentistId, clinicId).isEmpty()) {
                throw new BusinessException(Failures.BUSINESS_FAILURE, "Escolha um dentista desta clínica para vincular à conta.");
            }
            if (memberships.dentistAlreadyLinked(dentistId, userId)) {
                throw new BusinessException(Failures.BUSINESS_FAILURE, "Este dentista já está vinculado a outra conta.");
            }
        }
        memberships.grant(userId, clinicId, dentistId);
        audit.recordMutation("usuario_clinica", "VINCULO_CONCEDIDO", userId, actor.userId());
    }

    @Transactional
    public void revoke(DentalFlowUserPrincipal actor, Long clinicId, Long userId) {
        requireOwner(actor, clinicId);
        users.findLockedById(userId).orElseThrow(() -> new NotFoundException(Failures.NOT_FOUND, "Acesso não encontrado."));
        if (!memberships.revoke(userId, clinicId)) {
            throw new NotFoundException(Failures.NOT_FOUND, "Vínculo removível não encontrado.");
        }
        audit.recordMutation("usuario_clinica", "VINCULO_REMOVIDO", userId, actor.userId());
    }

    private static List<Long> requireOwner(DentalFlowUserPrincipal actor, Long clinicId) {
        var owned = ownedClinics(actor);
        if (!owned.contains(clinicId)) {
            throw new AccessDeniedException("A gestão de vínculos exige acesso de proprietária nesta clínica.");
        }
        return owned;
    }

    private static List<Long> ownedClinics(DentalFlowUserPrincipal actor) {
        List<Long> owned = actor.clinics().stream().filter(ClinicMembership::owner).map(ClinicMembership::id).toList();
        if (!"DENTISTA".equals(actor.accessLevel()) || owned.isEmpty()) {
            throw new AccessDeniedException("A gestão de clínicas exige acesso de proprietária.");
        }
        return owned;
    }

    public record Members(List<Member> items, boolean more) {}
}
