CREATE TABLE catalogo_imagen (
    sku text PRIMARY KEY REFERENCES catalogo_variante(sku),
    datos bytea NOT NULL CHECK (octet_length(datos) BETWEEN 1 AND 5242880),
    version bigint NOT NULL DEFAULT 1
);
ALTER TABLE venta_item ADD COLUMN comision_unidad numeric(14,2) NOT NULL DEFAULT 0 CHECK(comision_unidad>=0),
    ADD COLUMN motivo_sin_comision text NOT NULL DEFAULT '',
    ADD COLUMN turno_comision uuid REFERENCES caja_turno(id);
ALTER TABLE caja_movimiento ADD COLUMN anulada_version bigint, ADD COLUMN motivo_anulacion text;
CREATE INDEX venta_item_turno_comision ON venta_item(turno_comision) WHERE comision_unidad>0;
CREATE TABLE factura_sede (
    id uuid PRIMARY KEY, fecha timestamptz NOT NULL DEFAULT now(),
    sede text NOT NULL CHECK(btrim(sede)<>''), datos text NOT NULL CHECK(btrim(datos)<>''),
    descripcion text NOT NULL CHECK(btrim(descripcion)<>''), numero text UNIQUE NOT NULL CHECK(numero LIKE 'F_%')
);
