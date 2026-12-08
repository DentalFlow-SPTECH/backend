CREATE TABLE permissao_usuario (
    id_usuario BIGINT NOT NULL,
    permissao VARCHAR(48) NOT NULL,
    concedida BOOLEAN NOT NULL,
    PRIMARY KEY (id_usuario, permissao),
    CONSTRAINT fk_permissao_usuario FOREIGN KEY (id_usuario) REFERENCES usuario (id_usuario) ON DELETE CASCADE
);
