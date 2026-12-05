-- Tokens de renovação da sessão (JWT). Guarda só o hash SHA-256 do token, nunca o valor.
CREATE TABLE `refresh_token` (
  `id_refresh_token` bigint NOT NULL AUTO_INCREMENT,
  `id_usuario` bigint NOT NULL,
  `token_hash` char(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `expira_em` datetime NOT NULL,
  `criado_em` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `revogado_em` datetime DEFAULT NULL,
  PRIMARY KEY (`id_refresh_token`),
  UNIQUE KEY `uk_refresh_token_hash` (`token_hash`),
  KEY `idx_refresh_token_usuario` (`id_usuario`),
  CONSTRAINT `fk_refresh_token_usuario` FOREIGN KEY (`id_usuario`) REFERENCES `usuario` (`id_usuario`) ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
