-- Las copias JSON anteriores y posteriores se mantienen intactas al corregir el código.
ALTER TABLE catalogo_historial ADD COLUMN motivo_avanzado text, ADD COLUMN usuario_bd text;
ALTER TABLE stock_movimiento ADD COLUMN sku_original text;
ALTER TABLE catalogo_imagen DROP CONSTRAINT catalogo_imagen_sku_fkey,
    ADD FOREIGN KEY(sku) REFERENCES catalogo_variante(sku) ON UPDATE CASCADE;
ALTER TABLE stock_movimiento DROP CONSTRAINT stock_movimiento_sku_almacen_fkey,
    ADD FOREIGN KEY(sku,almacen) REFERENCES stock_saldo(sku,almacen) ON UPDATE CASCADE;
ALTER TABLE stock_minimo DROP CONSTRAINT stock_minimo_sku_almacen_fkey,
    ADD FOREIGN KEY(sku,almacen) REFERENCES stock_saldo(sku,almacen) ON UPDATE CASCADE;

CREATE TRIGGER reservar_correccion BEFORE UPDATE OF sku ON catalogo_variante
FOR EACH ROW WHEN (NEW.sku IS DISTINCT FROM OLD.sku) EXECUTE FUNCTION reservar_sku_catalogo();

-- Una ventana abierta antes de la corrección no puede volver a usar el código retirado.
CREATE FUNCTION validar_codigo_vigente() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF EXISTS(SELECT 1 FROM catalogo_sku_utilizado WHERE sku=NEW.sku)
       AND NOT EXISTS(SELECT 1 FROM catalogo_variante WHERE sku=NEW.sku) THEN
        RAISE EXCEPTION 'Código retirado. Actualiza el catálogo.';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER validar_codigo_venta BEFORE INSERT ON venta_item
FOR EACH ROW EXECUTE FUNCTION validar_codigo_vigente();
CREATE TRIGGER validar_codigo_stock BEFORE INSERT ON stock_saldo
FOR EACH ROW EXECUTE FUNCTION validar_codigo_vigente();

CREATE FUNCTION validar_minimo_entero() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.cantidad <> trunc(NEW.cantidad) AND EXISTS(
        SELECT 1 FROM stock_saldo WHERE sku=NEW.sku AND almacen=NEW.almacen AND NOT permite_fraccion
    ) THEN RAISE EXCEPTION 'El mínimo debe ser entero'; END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER validar_minimo BEFORE INSERT OR UPDATE ON stock_minimo
FOR EACH ROW EXECUTE FUNCTION validar_minimo_entero();
