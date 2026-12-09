ALTER TABLE usuario MODIFY id_clinica BIGINT NULL;

CREATE TABLE sistema_requisicao (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    momento DATETIME(3) NOT NULL,
    rota VARCHAR(180) NOT NULL,
    codigo SMALLINT NOT NULL,
    duracao_ms INT NOT NULL,
    INDEX ix_sistema_requisicao_momento (momento)
);
