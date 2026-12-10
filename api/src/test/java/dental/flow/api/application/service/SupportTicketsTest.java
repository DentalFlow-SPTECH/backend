package dental.flow.api.application.service;

import dental.flow.api.adapters.rest.out.persistence.repository.SupportRepository.Context;
import dental.flow.api.boot.exception.BusinessException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SupportTicketsTest {
    @Test
    void messagesRefuseEmptyTextLongTextAndCpf() {
        assertEquals("Cliquei e deu erro.", SupportTickets.message("  Cliquei e deu erro.\u0007  "));
        assertThrows(BusinessException.class, () -> SupportTickets.message("   "));
        assertThrows(BusinessException.class, () -> SupportTickets.message(null));
        assertThrows(BusinessException.class, () -> SupportTickets.message("x".repeat(2001)));
        assertThrows(BusinessException.class, () -> SupportTickets.message("A paciente 123.456.789-09 não aparece"));
        assertThrows(BusinessException.class, () -> SupportTickets.message("CPF 12345678909 sumiu"));
        assertEquals("Telefone (11) 98765-4321", SupportTickets.message("Telefone (11) 98765-4321"));
    }

    @Test
    void subjectIsTheFirstSentenceLimitedTo80Characters() {
        assertEquals("Não consigo fechar o mapa do dia", SupportTickets.subject("Não consigo fechar o mapa do dia. Apareceu um erro."));
        assertEquals("Erro. Ajuda", SupportTickets.subject("\n  Erro. Ajuda\nmais texto"));
        String subject = SupportTickets.subject("a".repeat(100));
        assertEquals(80, subject.length());
        assertTrue(subject.endsWith("…"));
    }

    @Test
    void contextDropsQueryStringsControlCharactersAndCpf() {
        var context = SupportTickets.sanitize(new Context("Pacientes ?busca=Maria", " 2026.12.09 ", "Edge\u0000 142",
                "422 · GET /patient?cpf=12345678909"));
        assertEquals("Pacientes", context.screen());
        assertEquals("2026.12.09", context.version());
        assertEquals("Edge 142", context.browser());
        assertEquals("422 · GET /patient", context.lastError());
        assertEquals("Agenda •••", SupportTickets.sanitize(new Context("Agenda 123.456.789-09", null, "", null)).screen());
        assertNull(SupportTickets.sanitize(new Context(null, null, "  ", null)).browser());
        assertNull(SupportTickets.sanitize(null).screen());
        assertEquals(120, SupportTickets.sanitize(new Context("x".repeat(300), null, null, null)).screen().length());
    }
}
