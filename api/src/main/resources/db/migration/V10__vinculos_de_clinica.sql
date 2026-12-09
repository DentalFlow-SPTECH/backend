ALTER TABLE dentista DROP INDEX uk_dentista_cro,
    ADD UNIQUE KEY uk_dentista_clinica_cro (id_clinica, cro);

CREATE TABLE usuario_clinica (
    id_usuario BIGINT NOT NULL,
    id_clinica BIGINT NOT NULL,
    id_dentista BIGINT NULL,
    proprietario BOOLEAN NOT NULL DEFAULT FALSE,
    PRIMARY KEY (id_usuario, id_clinica),
    UNIQUE KEY uk_vinculo_dentista (id_dentista),
    FOREIGN KEY (id_usuario) REFERENCES usuario (id_usuario) ON DELETE CASCADE,
    FOREIGN KEY (id_clinica) REFERENCES clinica (id_clinica) ON DELETE CASCADE,
    FOREIGN KEY (id_dentista) REFERENCES dentista (id_dentista) ON DELETE SET NULL
);

-- A clínica original permanece no cadastro do usuário. O primeiro dentista ativo assume sua propriedade.
INSERT INTO usuario_clinica (id_usuario, id_clinica, proprietario)
SELECT MIN(id_usuario), id_clinica, TRUE FROM usuario
WHERE nivel_acesso = 'DENTISTA' AND ativo = TRUE GROUP BY id_clinica;
