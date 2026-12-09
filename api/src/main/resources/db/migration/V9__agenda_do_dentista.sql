CREATE TABLE dentista_jornada (
    id_dentista BIGINT NOT NULL,
    dia_semana TINYINT NOT NULL,
    inicio TIME NOT NULL,
    fim TIME NOT NULL,
    PRIMARY KEY (id_dentista, dia_semana, inicio),
    FOREIGN KEY (id_dentista) REFERENCES dentista (id_dentista),
    CHECK (dia_semana BETWEEN 1 AND 7 AND inicio < fim)
);

CREATE TABLE dentista_bloqueio (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    id_dentista BIGINT NOT NULL,
    inicio DATETIME NOT NULL,
    fim DATETIME NOT NULL,
    tipo VARCHAR(12) NOT NULL,
    motivo VARCHAR(160) NOT NULL,
    FOREIGN KEY (id_dentista) REFERENCES dentista (id_dentista),
    INDEX ix_bloqueio_dentista_inicio (id_dentista, inicio),
    CHECK (inicio < fim AND tipo IN ('FOLGA', 'FERIAS', 'AUSENCIA'))
);
