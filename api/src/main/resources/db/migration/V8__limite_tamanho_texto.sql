-- O tamanho do texto da conta passa a ir até 150%. Acima disso o layout de computador não comporta
-- os textos; para mais, a orientação é usar o zoom do navegador, que troca para o layout de celular.
UPDATE preferencia_usuario SET tamanho_texto = 150 WHERE tamanho_texto > 150;
ALTER TABLE preferencia_usuario DROP CHECK ck_preferencia_tamanho_texto;
ALTER TABLE preferencia_usuario ADD CONSTRAINT ck_preferencia_tamanho_texto CHECK (tamanho_texto BETWEEN 100 AND 150);
