-- T04 (HU22): o primeiro admin institucional é criado na instalação (arquitetura, seção 2).
-- E-mail, nome e senha vêm dos placeholders do Flyway (application.yml): em produção, defina
-- ADMIN_EMAIL e ADMIN_SENHA (sem aspas simples); no perfil dev a senha padrão é a do README.
-- Se já existir algum admin (por exemplo, criado pelo seed de desenvolvimento antes desta
-- migração), não faz nada.

CREATE EXTENSION IF NOT EXISTS pgcrypto;

DO $$
DECLARE
    novo_id BIGINT;
BEGIN
    IF EXISTS (SELECT 1 FROM usuario WHERE papel = 'ADMIN_INSTITUCIONAL') THEN
        RETURN;
    END IF;
    IF '${admin_senha}' = '' THEN
        RAISE EXCEPTION 'Defina ADMIN_SENHA para criar o primeiro admin institucional';
    END IF;

    -- crypt + gen_salt('bf') gera o mesmo formato BCrypt usado pela API
    INSERT INTO usuario (email, nome, senha_hash, papel)
    VALUES (lower('${admin_email}'), '${admin_nome}', crypt('${admin_senha}', gen_salt('bf', 10)),
            'ADMIN_INSTITUCIONAL')
    RETURNING id INTO novo_id;

    INSERT INTO admin_institucional (usuario_id) VALUES (novo_id);
END
$$;
