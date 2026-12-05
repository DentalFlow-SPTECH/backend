-- Esquema do Dental Flow em 05/12/2026, igual ao SQL da infra (docker/db/dentalflow.sql), sem dados.
-- Bancos que já existem recebem baseline nesta versão (spring.flyway.baseline-on-migrate) e não rodam este arquivo.
SET FOREIGN_KEY_CHECKS = 0;

CREATE TABLE `agendamento` (
  `id_agendamento` bigint NOT NULL AUTO_INCREMENT,
  `id_clinica` bigint NOT NULL,
  `id_paciente` bigint NOT NULL,
  `id_dentista` bigint NOT NULL,
  `id_procedimento` bigint NOT NULL,
  `id_usuario` bigint DEFAULT NULL,
  `data_hora` datetime NOT NULL,
  `status` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'AGENDADO',
  `observacoes` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  PRIMARY KEY (`id_agendamento`),
  KEY `idx_agend_clinica` (`id_clinica`),
  KEY `idx_agend_paciente` (`id_paciente`),
  KEY `idx_agend_dentista_data` (`id_dentista`,`data_hora`),
  KEY `idx_agend_dashboard` (`id_clinica`,`data_hora`,`id_dentista`,`status`),
  KEY `idx_agend_procedimento` (`id_procedimento`),
  KEY `idx_agend_usuario` (`id_usuario`),
  CONSTRAINT `fk_agend_clinica` FOREIGN KEY (`id_clinica`) REFERENCES `clinica` (`id_clinica`) ON DELETE RESTRICT ON UPDATE CASCADE,
  CONSTRAINT `fk_agend_dentista` FOREIGN KEY (`id_dentista`) REFERENCES `dentista` (`id_dentista`) ON DELETE RESTRICT ON UPDATE CASCADE,
  CONSTRAINT `fk_agend_paciente` FOREIGN KEY (`id_paciente`) REFERENCES `paciente` (`id_paciente`) ON DELETE RESTRICT ON UPDATE CASCADE,
  CONSTRAINT `fk_agend_procedimento` FOREIGN KEY (`id_procedimento`) REFERENCES `procedimento` (`id_procedimento`) ON DELETE RESTRICT ON UPDATE CASCADE,
  CONSTRAINT `fk_agend_usuario` FOREIGN KEY (`id_usuario`) REFERENCES `usuario` (`id_usuario`) ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `atendimento` (
  `id_atendimento` bigint NOT NULL AUTO_INCREMENT,
  `id_mapa_diario` bigint NOT NULL,
  `id_agendamento` bigint DEFAULT NULL,
  `id_paciente` bigint DEFAULT NULL,
  `id_dentista` bigint DEFAULT NULL,
  `id_procedimento` bigint DEFAULT NULL,
  `numero_linha` int NOT NULL,
  `numero_ficha` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `nome_paciente` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `hora_agendada` time DEFAULT NULL,
  `hora_entrada` time DEFAULT NULL,
  `hora_saida` time DEFAULT NULL,
  `hora_retorno` time DEFAULT NULL,
  `codigo_pagamento` varchar(10) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `valor` decimal(10,2) DEFAULT '0.00',
  `tipo_atendimento` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'CLINICO',
  `conferido` tinyint(1) DEFAULT '0',
  PRIMARY KEY (`id_atendimento`),
  UNIQUE KEY `uk_atendimento_mapa_linha` (`id_mapa_diario`,`numero_linha`),
  KEY `idx_atendimento_mapa` (`id_mapa_diario`),
  KEY `idx_atendimento_agendamento` (`id_agendamento`),
  KEY `idx_atendimento_paciente` (`id_paciente`),
  KEY `idx_atendimento_dentista` (`id_dentista`),
  KEY `idx_atendimento_procedimento` (`id_procedimento`),
  CONSTRAINT `fk_atendimento_agendamento` FOREIGN KEY (`id_agendamento`) REFERENCES `agendamento` (`id_agendamento`) ON DELETE SET NULL ON UPDATE CASCADE,
  CONSTRAINT `fk_atendimento_dentista` FOREIGN KEY (`id_dentista`) REFERENCES `dentista` (`id_dentista`) ON DELETE SET NULL ON UPDATE CASCADE,
  CONSTRAINT `fk_atendimento_mapa` FOREIGN KEY (`id_mapa_diario`) REFERENCES `mapa_diario` (`id_mapa_diario`) ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT `fk_atendimento_paciente` FOREIGN KEY (`id_paciente`) REFERENCES `paciente` (`id_paciente`) ON DELETE SET NULL ON UPDATE CASCADE,
  CONSTRAINT `fk_atendimento_procedimento` FOREIGN KEY (`id_procedimento`) REFERENCES `procedimento` (`id_procedimento`) ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `auditoria` (
  `id_auditoria` bigint NOT NULL AUTO_INCREMENT,
  `tabela` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `id_registro` bigint NOT NULL,
  `acao` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `valor_anterior` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci,
  `valor_novo` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci,
  `id_usuario` bigint NOT NULL,
  `data_hora` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id_auditoria`),
  KEY `idx_auditoria_registro` (`tabela`,`id_registro`,`data_hora`),
  KEY `idx_auditoria_usuario` (`id_usuario`),
  CONSTRAINT `fk_auditoria_usuario` FOREIGN KEY (`id_usuario`) REFERENCES `usuario` (`id_usuario`) ON DELETE RESTRICT ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `clinica` (
  `id_clinica` bigint NOT NULL AUTO_INCREMENT,
  `nome` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `cnpj` varchar(18) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `endereco` varchar(150) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `telefone` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  PRIMARY KEY (`id_clinica`),
  UNIQUE KEY `uk_clinica_cnpj` (`cnpj`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `dentista` (
  `id_dentista` bigint NOT NULL AUTO_INCREMENT,
  `id_clinica` bigint NOT NULL,
  `nome` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `cro` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `especialidade` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `telefone` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  PRIMARY KEY (`id_dentista`),
  UNIQUE KEY `uk_dentista_cro` (`cro`),
  KEY `idx_dentista_clinica` (`id_clinica`),
  CONSTRAINT `fk_dentista_clinica` FOREIGN KEY (`id_clinica`) REFERENCES `clinica` (`id_clinica`) ON DELETE RESTRICT ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `despesa` (
  `id_despesa` bigint NOT NULL AUTO_INCREMENT,
  `id_mapa_diario` bigint NOT NULL,
  `descricao` varchar(150) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `valor` decimal(10,2) DEFAULT '0.00',
  PRIMARY KEY (`id_despesa`),
  KEY `idx_despesa_mapa` (`id_mapa_diario`),
  CONSTRAINT `fk_despesa_mapa` FOREIGN KEY (`id_mapa_diario`) REFERENCES `mapa_diario` (`id_mapa_diario`) ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `equipamento` (
  `id_equipamento` bigint NOT NULL AUTO_INCREMENT,
  `id_clinica` bigint NOT NULL,
  `nome` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `descricao` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `valor_aquisicao` decimal(12,2) NOT NULL DEFAULT '0.00',
  `vida_util_usos` int NOT NULL,
  `usos_realizados` int NOT NULL DEFAULT '0',
  `custo_por_uso` decimal(12,2) NOT NULL DEFAULT '0.00',
  `ativo` tinyint(1) NOT NULL DEFAULT '1',
  PRIMARY KEY (`id_equipamento`),
  UNIQUE KEY `uk_equipamento_clinica_nome` (`id_clinica`,`nome`),
  KEY `idx_equipamento_clinica_ativo` (`id_clinica`,`ativo`),
  CONSTRAINT `fk_equipamento_clinica` FOREIGN KEY (`id_clinica`) REFERENCES `clinica` (`id_clinica`) ON DELETE RESTRICT ON UPDATE CASCADE,
  CONSTRAINT `chk_equipamento_valores` CHECK (((`valor_aquisicao` >= 0) and (`vida_util_usos` > 0) and (`usos_realizados` >= 0) and (`custo_por_uso` >= 0)))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `escala_equipe` (
  `id_escala_equipe` bigint NOT NULL AUTO_INCREMENT,
  `id_mapa_diario` bigint NOT NULL,
  `id_usuario` bigint DEFAULT NULL,
  `nome_funcionario` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `funcao` varchar(30) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `hora_inicio` time DEFAULT NULL,
  `hora_saida_almoco` time DEFAULT NULL,
  `hora_volta_almoco` time DEFAULT NULL,
  `hora_final` time DEFAULT NULL,
  PRIMARY KEY (`id_escala_equipe`),
  KEY `idx_escala_equipe_mapa` (`id_mapa_diario`),
  KEY `idx_escala_equipe_usuario` (`id_usuario`),
  CONSTRAINT `fk_escala_equipe_mapa` FOREIGN KEY (`id_mapa_diario`) REFERENCES `mapa_diario` (`id_mapa_diario`) ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT `fk_escala_equipe_usuario` FOREIGN KEY (`id_usuario`) REFERENCES `usuario` (`id_usuario`) ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `insumo` (
  `id_insumo` bigint NOT NULL AUTO_INCREMENT,
  `id_clinica` bigint NOT NULL,
  `nome` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `unidade` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `custo_unitario` decimal(12,2) NOT NULL DEFAULT '0.00',
  `estoque_atual` decimal(12,3) NOT NULL DEFAULT '0.000',
  `estoque_minimo` decimal(12,3) NOT NULL DEFAULT '0.000',
  `ativo` tinyint(1) NOT NULL DEFAULT '1',
  PRIMARY KEY (`id_insumo`),
  UNIQUE KEY `uk_insumo_clinica_nome` (`id_clinica`,`nome`),
  KEY `idx_insumo_clinica_ativo` (`id_clinica`,`ativo`),
  CONSTRAINT `fk_insumo_clinica` FOREIGN KEY (`id_clinica`) REFERENCES `clinica` (`id_clinica`) ON DELETE RESTRICT ON UPDATE CASCADE,
  CONSTRAINT `chk_insumo_valores` CHECK (((`custo_unitario` >= 0) and (`estoque_atual` >= 0) and (`estoque_minimo` >= 0)))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `mapa_diario` (
  `id_mapa_diario` bigint NOT NULL AUTO_INCREMENT,
  `id_clinica` bigint NOT NULL,
  `id_dentista` bigint NOT NULL,
  `id_usuario_atendente` bigint DEFAULT NULL,
  `id_usuario_conferente` bigint DEFAULT NULL,
  `id_usuario_escritorio` bigint DEFAULT NULL,
  `data_mapa` date NOT NULL,
  `dia_semana` varchar(15) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `data_conferencia` date DEFAULT NULL,
  `total_clinico` decimal(10,2) DEFAULT '0.00',
  `total_protese` decimal(10,2) DEFAULT '0.00',
  `bruto_clinico` decimal(10,2) DEFAULT '0.00',
  `bruto_pediatria_cirurgia` decimal(10,2) DEFAULT '0.00',
  `bruto_geral` decimal(10,2) DEFAULT '0.00',
  `total_despesas` decimal(10,2) DEFAULT '0.00',
  `valor_liquido` decimal(10,2) DEFAULT '0.00',
  `desconto_cartoes` decimal(10,2) DEFAULT '0.00',
  `desconto_cheque_pre` decimal(10,2) DEFAULT '0.00',
  `desconto_cheque_vista` decimal(10,2) DEFAULT '0.00',
  `desconto_vales` decimal(10,2) DEFAULT '0.00',
  `desconto_outros` decimal(10,2) DEFAULT '0.00',
  `total_liquido` decimal(10,2) DEFAULT '0.00',
  `saldo_final` decimal(10,2) DEFAULT '0.00',
  `qtd_pacientes` int DEFAULT '0',
  `qtd_moldagens` int DEFAULT '0',
  `qtd_mordidas` int DEFAULT '0',
  `qtd_provas` int DEFAULT '0',
  `qtd_entregas` int DEFAULT '0',
  `qtd_repeticoes` int DEFAULT '0',
  `observacoes` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci,
  `status` varchar(15) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'ABERTO',
  `data_fechamento` datetime DEFAULT NULL,
  PRIMARY KEY (`id_mapa_diario`),
  UNIQUE KEY `uk_mapa_diario_clinica_dentista_data` (`id_clinica`,`id_dentista`,`data_mapa`),
  KEY `idx_mapa_diario_clinica` (`id_clinica`),
  KEY `idx_mapa_diario_dentista` (`id_dentista`),
  KEY `idx_mapa_diario_data` (`data_mapa`),
  KEY `idx_mapa_dashboard` (`id_clinica`,`data_mapa`,`id_dentista`),
  KEY `idx_mapa_diario_atendente` (`id_usuario_atendente`),
  KEY `idx_mapa_diario_conferente` (`id_usuario_conferente`),
  KEY `idx_mapa_diario_escritorio` (`id_usuario_escritorio`),
  CONSTRAINT `fk_mapa_diario_atendente` FOREIGN KEY (`id_usuario_atendente`) REFERENCES `usuario` (`id_usuario`) ON DELETE SET NULL ON UPDATE CASCADE,
  CONSTRAINT `fk_mapa_diario_clinica` FOREIGN KEY (`id_clinica`) REFERENCES `clinica` (`id_clinica`) ON DELETE RESTRICT ON UPDATE CASCADE,
  CONSTRAINT `fk_mapa_diario_conferente` FOREIGN KEY (`id_usuario_conferente`) REFERENCES `usuario` (`id_usuario`) ON DELETE SET NULL ON UPDATE CASCADE,
  CONSTRAINT `fk_mapa_diario_dentista` FOREIGN KEY (`id_dentista`) REFERENCES `dentista` (`id_dentista`) ON DELETE RESTRICT ON UPDATE CASCADE,
  CONSTRAINT `fk_mapa_diario_escritorio` FOREIGN KEY (`id_usuario_escritorio`) REFERENCES `usuario` (`id_usuario`) ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `movimentacao_insumo` (
  `id_movimentacao` bigint NOT NULL AUTO_INCREMENT,
  `id_insumo` bigint NOT NULL,
  `id_usuario` bigint NOT NULL,
  `tipo` varchar(10) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `quantidade` decimal(12,3) NOT NULL,
  `custo_unitario_na_data` decimal(12,2) NOT NULL DEFAULT '0.00',
  `motivo` varchar(150) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `data_movimentacao` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id_movimentacao`),
  KEY `idx_mov_insumo_data` (`id_insumo`,`data_movimentacao`),
  KEY `fk_mov_usuario` (`id_usuario`),
  CONSTRAINT `fk_mov_insumo` FOREIGN KEY (`id_insumo`) REFERENCES `insumo` (`id_insumo`) ON DELETE RESTRICT ON UPDATE CASCADE,
  CONSTRAINT `fk_mov_usuario` FOREIGN KEY (`id_usuario`) REFERENCES `usuario` (`id_usuario`) ON DELETE RESTRICT ON UPDATE CASCADE,
  CONSTRAINT `chk_mov_quantidade` CHECK ((`quantidade` >= 0)),
  CONSTRAINT `chk_mov_tipo` CHECK ((`tipo` in (_latin1'ENTRADA',_latin1'SAIDA',_latin1'AJUSTE')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `paciente` (
  `id_paciente` bigint NOT NULL AUTO_INCREMENT,
  `id_clinica` bigint NOT NULL,
  `nome` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `cpf` varchar(14) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `endereco` varchar(150) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `bairro` varchar(80) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `cep` varchar(9) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `telefone` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `email` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `data_nascimento` date DEFAULT NULL,
  PRIMARY KEY (`id_paciente`),
  UNIQUE KEY `uk_paciente_clinica_cpf` (`id_clinica`,`cpf`),
  KEY `idx_paciente_clinica` (`id_clinica`),
  CONSTRAINT `fk_paciente_clinica` FOREIGN KEY (`id_clinica`) REFERENCES `clinica` (`id_clinica`) ON DELETE RESTRICT ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `procedimento` (
  `id_procedimento` bigint NOT NULL AUTO_INCREMENT,
  `id_clinica` bigint NOT NULL,
  `nome` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `valor` decimal(10,2) DEFAULT NULL,
  `duracao_minutos` int DEFAULT NULL,
  PRIMARY KEY (`id_procedimento`),
  KEY `idx_procedimento_clinica` (`id_clinica`),
  CONSTRAINT `fk_procedimento_clinica` FOREIGN KEY (`id_clinica`) REFERENCES `clinica` (`id_clinica`) ON DELETE RESTRICT ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `usuario` (
  `id_usuario` bigint NOT NULL AUTO_INCREMENT,
  `id_clinica` bigint NOT NULL,
  `id_dentista` bigint DEFAULT NULL,
  `nome` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `login` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `senha_hash` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `nivel_acesso` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `ativo` tinyint(1) NOT NULL DEFAULT '1',
  PRIMARY KEY (`id_usuario`),
  UNIQUE KEY `uk_usuario_login` (`login`),
  UNIQUE KEY `uk_usuario_dentista` (`id_dentista`),
  KEY `idx_usuario_clinica` (`id_clinica`),
  CONSTRAINT `fk_usuario_clinica` FOREIGN KEY (`id_clinica`) REFERENCES `clinica` (`id_clinica`) ON DELETE RESTRICT ON UPDATE CASCADE,
  CONSTRAINT `fk_usuario_dentista` FOREIGN KEY (`id_dentista`) REFERENCES `dentista` (`id_dentista`) ON DELETE RESTRICT ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `vale` (
  `id_vale` bigint NOT NULL AUTO_INCREMENT,
  `id_mapa_diario` bigint NOT NULL,
  `nome_responsavel` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `numero_ficha` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `valor` decimal(10,2) DEFAULT '0.00',
  `descricao` varchar(150) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `conferido` tinyint(1) DEFAULT '0',
  PRIMARY KEY (`id_vale`),
  KEY `idx_vale_mapa` (`id_mapa_diario`),
  CONSTRAINT `fk_vale_mapa` FOREIGN KEY (`id_mapa_diario`) REFERENCES `mapa_diario` (`id_mapa_diario`) ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE VIEW `vw_dashboard_mensal` AS select `mapa_diario`.`id_clinica` AS `id_clinica`,`mapa_diario`.`id_dentista` AS `id_dentista`,year(`mapa_diario`.`data_mapa`) AS `ano`,month(`mapa_diario`.`data_mapa`) AS `mes`,count(0) AS `dias_registrados`,sum(`mapa_diario`.`total_clinico`) AS `total_clinico`,sum(`mapa_diario`.`total_protese`) AS `total_protese`,sum(`mapa_diario`.`bruto_clinico`) AS `bruto_clinico`,sum(`mapa_diario`.`bruto_pediatria_cirurgia`) AS `bruto_pediatria_cirurgia`,sum(`mapa_diario`.`bruto_geral`) AS `bruto_geral`,sum(`mapa_diario`.`total_despesas`) AS `total_despesas`,sum(`mapa_diario`.`desconto_cartoes`) AS `desconto_cartoes`,sum(`mapa_diario`.`desconto_cheque_pre`) AS `desconto_cheque_pre`,sum(`mapa_diario`.`desconto_cheque_vista`) AS `desconto_cheque_vista`,sum(`mapa_diario`.`desconto_vales`) AS `desconto_vales`,sum(`mapa_diario`.`desconto_outros`) AS `desconto_outros`,sum(`mapa_diario`.`total_liquido`) AS `total_liquido`,sum(`mapa_diario`.`saldo_final`) AS `saldo_final`,cast(sum(`mapa_diario`.`qtd_pacientes`) as signed) AS `qtd_pacientes`,cast(sum(`mapa_diario`.`qtd_moldagens`) as signed) AS `qtd_moldagens`,cast(sum(`mapa_diario`.`qtd_mordidas`) as signed) AS `qtd_mordidas`,cast(sum(`mapa_diario`.`qtd_provas`) as signed) AS `qtd_provas`,cast(sum(`mapa_diario`.`qtd_entregas`) as signed) AS `qtd_entregas`,cast(sum(`mapa_diario`.`qtd_repeticoes`) as signed) AS `qtd_repeticoes` from `mapa_diario` group by `mapa_diario`.`id_clinica`,`mapa_diario`.`id_dentista`,year(`mapa_diario`.`data_mapa`),month(`mapa_diario`.`data_mapa`);

SET FOREIGN_KEY_CHECKS = 1;
