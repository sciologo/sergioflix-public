-- Las fichas originales siguen intactas cuando se renueva Cinemeta.
CREATE TABLE catalog_es (
    content_id text PRIMARY KEY,
    synopsis text NOT NULL CHECK (length(synopsis) BETWEEN 1 AND 600),
    created_at timestamptz NOT NULL DEFAULT now()
);

-- Una reserva irreversible por mes local, incluso si se pierde la respuesta HTTP.
CREATE TABLE translation_month (
    month date PRIMARY KEY CHECK (extract(day FROM month) = 1),
    status text NOT NULL,
    reserved_nusd bigint NOT NULL CHECK (reserved_nusd BETWEEN 0 AND 500000000),
    batch_id text UNIQUE,
    targets jsonb NOT NULL,
    saved integer NOT NULL DEFAULT 0,
    input_tokens bigint NOT NULL DEFAULT 0,
    output_tokens bigint NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);
