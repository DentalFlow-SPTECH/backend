CREATE TABLE cobranca_convenio (
    id_cobranca BIGINT NOT NULL AUTO_INCREMENT,
    id_atendimento BIGINT NOT NULL,
    procedimento VARCHAR(100) NOT NULL,
    operadora VARCHAR(100) NOT NULL,
    guia VARCHAR(60),
    prazo DATE,
    comprovantes_pendentes VARCHAR(400),
    valor_cobranca DECIMAL(12,2),
    situacao VARCHAR(30) NOT NULL,
    valor_glosado DECIMAL(12,2) NOT NULL DEFAULT 0,
    valor_recuperado DECIMAL(12,2) NOT NULL DEFAULT 0,
    motivo_glosa VARCHAR(400),
    versao BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id_cobranca),
    UNIQUE KEY uk_cobranca_atendimento (id_atendimento),
    CONSTRAINT fk_cobranca_atendimento FOREIGN KEY (id_atendimento) REFERENCES atendimento (id_atendimento),
    CONSTRAINT ck_cobranca_valores CHECK (
        (valor_cobranca IS NULL OR valor_cobranca > 0)
        AND valor_glosado >= 0 AND valor_glosado <= COALESCE(valor_cobranca, 0)
        AND valor_recuperado BETWEEN 0 AND valor_glosado
    )
) DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

CREATE TABLE cobranca_convenio_evento (
    id_evento BIGINT NOT NULL AUTO_INCREMENT,
    id_cobranca BIGINT NOT NULL,
    id_usuario BIGINT NOT NULL,
    acao VARCHAR(30) NOT NULL,
    data_evento DATE NOT NULL,
    registrado_em DATETIME(6) NOT NULL,
    valor DECIMAL(12,2),
    observacao VARCHAR(400),
    PRIMARY KEY (id_evento),
    KEY idx_cobranca_evento (id_cobranca, id_evento),
    CONSTRAINT fk_cobranca_evento FOREIGN KEY (id_cobranca) REFERENCES cobranca_convenio (id_cobranca),
    CONSTRAINT fk_cobranca_evento_usuario FOREIGN KEY (id_usuario) REFERENCES usuario (id_usuario)
) DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
