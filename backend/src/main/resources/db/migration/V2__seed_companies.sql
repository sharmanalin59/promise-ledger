INSERT INTO companies (id, name, ticker, created_at, updated_at) VALUES
    (gen_random_uuid()::text, 'KPIT Technologies',  'KPITTECH',   CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6)),
    (gen_random_uuid()::text, 'Coforge',            'COFORGE',    CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6)),
    (gen_random_uuid()::text, 'Newgen Software',    'NEWGEN',     CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6)),
    (gen_random_uuid()::text, 'Persistent Systems', 'PERSISTENT', CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6)),
    (gen_random_uuid()::text, 'LTIMindtree',        'LTIM',       CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6));
