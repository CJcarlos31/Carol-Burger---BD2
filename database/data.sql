INSERT INTO usuarios (nombre, rol, pin) VALUES
 ('Mostrador', 'mostrador', '1234'), ('Cocina', 'cocina', '1234'), ('Administrador', 'admin', '9999')
ON CONFLICT (rol) DO UPDATE SET nombre=EXCLUDED.nombre, pin=EXCLUDED.pin, activo=TRUE;
INSERT INTO menu (nombre, precio, emo, tipo, stock) VALUES
 ('Hamburguesa clásica',15000,'🍔','hamburguesa',100), ('Hamburguesa doble',22000,'🍔','hamburguesa',100),
 ('Perro caliente',12000,'🌭','hamburguesa',100), ('Salchipapa',14000,'🍟','plato',100),
 ('Papas francesas',7000,'🍟','plato',100), ('Gaseosa 400 ml',4000,'🥤','bebida',100),
 ('Jugo natural',6000,'🧃','bebida',100), ('Agua',3000,'💧','bebida',100)
ON CONFLICT DO NOTHING;
