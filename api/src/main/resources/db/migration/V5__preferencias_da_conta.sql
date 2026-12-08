CREATE TABLE preferencia_usuario (
    id_usuario BIGINT NOT NULL,
    tamanho_texto SMALLINT UNSIGNED NOT NULL,
    tema VARCHAR(12) NOT NULL,
    vlibras_ativo BOOLEAN NOT NULL,
    PRIMARY KEY (id_usuario),
    CONSTRAINT fk_preferencia_usuario FOREIGN KEY (id_usuario) REFERENCES usuario (id_usuario) ON DELETE CASCADE,
    CONSTRAINT ck_preferencia_tamanho_texto CHECK (tamanho_texto BETWEEN 100 AND 200),
    CONSTRAINT ck_preferencia_tema CHECK (tema IN ('LIGHT', 'DARK', 'CONTRAST'))
);
