-- Pedidos de ajuda da clínica para a equipe Dental Flow. Não guardam dados de pacientes:
-- o texto é escrito pela clínica (a API recusa CPF) e o contexto anexado é técnico (tela, versão, navegador, último erro).
CREATE TABLE suporte_pedido (
    id_pedido BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    id_clinica BIGINT NOT NULL,
    id_usuario BIGINT NOT NULL,
    assunto VARCHAR(120) NOT NULL,
    situacao VARCHAR(20) NOT NULL,
    tela VARCHAR(120) NULL,
    versao VARCHAR(40) NULL,
    navegador VARCHAR(120) NULL,
    ultimo_erro VARCHAR(160) NULL,
    criado_em DATETIME NOT NULL,
    atualizado_em DATETIME NOT NULL,
    resposta_nao_lida BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT fk_suporte_pedido_clinica FOREIGN KEY (id_clinica) REFERENCES clinica (id_clinica),
    CONSTRAINT fk_suporte_pedido_usuario FOREIGN KEY (id_usuario) REFERENCES usuario (id_usuario),
    INDEX ix_suporte_pedido_situacao (situacao, atualizado_em),
    INDEX ix_suporte_pedido_usuario (id_usuario, atualizado_em)
);

CREATE TABLE suporte_mensagem (
    id_mensagem BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    id_pedido BIGINT NOT NULL,
    id_usuario BIGINT NOT NULL,
    da_equipe BOOLEAN NOT NULL,
    texto VARCHAR(2000) NOT NULL,
    criado_em DATETIME NOT NULL,
    CONSTRAINT fk_suporte_mensagem_pedido FOREIGN KEY (id_pedido) REFERENCES suporte_pedido (id_pedido),
    CONSTRAINT fk_suporte_mensagem_usuario FOREIGN KEY (id_usuario) REFERENCES usuario (id_usuario),
    INDEX ix_suporte_mensagem_pedido (id_pedido, criado_em)
);
