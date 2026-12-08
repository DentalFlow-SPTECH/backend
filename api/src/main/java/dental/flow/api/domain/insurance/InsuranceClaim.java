package dental.flow.api.domain.insurance;

import dental.flow.api.boot.exception.BusinessException;
import dental.flow.api.boot.exception.Failures;

import java.math.BigDecimal;
import java.time.LocalDate;

public record InsuranceClaim(Long id, long visitId, Details details, Status status, BigDecimal denied,
                             BigDecimal recovered, String denialReason, long version) {
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("9999999999.99");

    public enum Status {
        AGUARDANDO_COMPROVANTES, PRONTA_ENVIO, AGUARDANDO_RETORNO, SEM_GLOSA,
        GLOSA_ABERTA, EM_RECURSO, RECUPERADA, ENCERRADA
    }

    public enum Action {
        ENVIAR, REGISTRAR_SEM_GLOSA, REGISTRAR_GLOSA, REGISTRAR_RECURSO, REGISTRAR_RECUPERACAO, ENCERRAR
    }

    public record Details(String procedure, String operator, String guide, BigDecimal amount,
                          LocalDate deadline, String missingDocuments) {
        public Details {
            procedure = required(procedure, 100, "Informe o procedimento.");
            operator = required(operator, 100, "Informe o convênio.");
            guide = optional(guide, 60);
            amount = amount == null ? null : positiveMoney(amount);
            missingDocuments = optional(missingDocuments, 400);
        }

        private Status preparationStatus() {
            return missingDocuments == null ? Status.PRONTA_ENVIO : Status.AGUARDANDO_COMPROVANTES;
        }
    }

    public static InsuranceClaim prepare(long visitId, Details details) {
        return new InsuranceClaim(null, visitId, details, details.preparationStatus(), BigDecimal.ZERO, BigDecimal.ZERO, null, 0);
    }

    public InsuranceClaim edit(Details changes) {
        require(status == Status.PRONTA_ENVIO || status == Status.AGUARDANDO_COMPROVANTES,
                "Os dados da cobrança podem ser editados durante a preparação do envio.");
        return new InsuranceClaim(id, visitId, changes, changes.preparationStatus(), denied, recovered, denialReason, version + 1);
    }

    public BigDecimal remaining() {
        return denied.subtract(recovered);
    }

    public InsuranceClaim apply(Action action, BigDecimal amount, String note) {
        if (action == null) {
            throw rule("Escolha a ação da cobrança.");
        }
        return switch (action) {
            case ENVIAR -> sent();
            case REGISTRAR_SEM_GLOSA -> {
                require(status == Status.AGUARDANDO_RETORNO, "O retorno exige uma cobrança enviada.");
                yield next(Status.SEM_GLOSA, denied, recovered, denialReason);
            }
            case REGISTRAR_GLOSA -> {
                require(status == Status.AGUARDANDO_RETORNO, "A glosa exige uma cobrança enviada.");
                BigDecimal refused = positiveMoney(amount);
                require(refused.compareTo(details.amount()) <= 0, "O valor glosado deve caber no valor apresentado.");
                yield next(Status.GLOSA_ABERTA, refused, recovered, required(note, 400, "Informe o motivo da glosa."));
            }
            case REGISTRAR_RECURSO -> {
                require(status == Status.GLOSA_ABERTA, "O recurso exige uma glosa em aberto.");
                yield next(Status.EM_RECURSO, denied, recovered, denialReason);
            }
            case REGISTRAR_RECUPERACAO -> recovered(amount);
            case ENCERRAR -> {
                requireOpenDenial();
                required(note, 400, "Informe o motivo do encerramento.");
                yield next(Status.ENCERRADA, denied, recovered, denialReason);
            }
        };
    }

    private InsuranceClaim sent() {
        require(status == Status.PRONTA_ENVIO, "Resolva os comprovantes pendentes para registrar o envio.");
        require(details.amount() != null && details.guide() != null, "Preencha a guia e o valor da cobrança antes de registrar o envio.");
        return next(Status.AGUARDANDO_RETORNO, denied, recovered, denialReason);
    }

    private InsuranceClaim recovered(BigDecimal amount) {
        requireOpenDenial();
        BigDecimal value = positiveMoney(amount);
        require(value.compareTo(remaining()) <= 0, "O valor recuperado deve caber no saldo glosado.");
        Status nextStatus = value.compareTo(remaining()) == 0 ? Status.RECUPERADA : Status.GLOSA_ABERTA;
        return next(nextStatus, denied, recovered.add(value), denialReason);
    }

    private void requireOpenDenial() {
        require(status == Status.GLOSA_ABERTA || status == Status.EM_RECURSO, "Esta ação exige uma glosa em aberto ou em recurso.");
    }

    private InsuranceClaim next(Status target, BigDecimal refused, BigDecimal regained, String reason) {
        return new InsuranceClaim(id, visitId, details, target, refused, regained, reason, version + 1);
    }

    private static BigDecimal positiveMoney(BigDecimal value) {
        require(value != null && value.signum() > 0 && value.compareTo(MAX_AMOUNT) <= 0
                        && value.stripTrailingZeros().scale() <= 2,
                "Informe um valor em reais maior que zero e com até duas casas decimais.");
        return value.setScale(2);
    }

    private static String required(String text, int max, String message) {
        String value = optional(text, max);
        require(value != null, message);
        return value;
    }

    public static String optional(String text, int max) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String value = text.strip();
        require(value.length() <= max, "Use no máximo " + max + " caracteres.");
        return value;
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw rule(message);
        }
    }

    private static BusinessException rule(String message) {
        return new BusinessException(Failures.BUSINESS_FAILURE, message);
    }
}
