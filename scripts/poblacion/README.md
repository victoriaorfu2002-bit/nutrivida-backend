# Carga de la población de ejemplo

Carga en una base vacía 25 cuentas (1 administrador, 4 nutricionistas y 20 pacientes), 9 servicios, 168 citas, 138 pagos simulados, 20 fichas, 121 mediciones, 121 evoluciones, 40 planes alimentarios y 6 solicitudes de contacto. Todos los datos son de ejemplo.

- `maestro.json`: datos con identificadores lógicos (`usr-`, `pac-`, `cit-`…), sin contraseñas ni identificadores de MongoDB.
- `cargar-poblacion.js`: transforma el maestro y lo inserta con `mongosh`. No borra ni modifica documentos existentes.

No mezclar con `../sembrar-datos-demo.mjs`: son dos cargas distintas.

## Requisitos

- MongoDB 6 o superior y `mongosh`.
- Los tres servicios iniciados al menos una vez contra la base de destino, con `NUTRIVIDA_ADMIN_CORREO` y `NUTRIVIDA_ADMIN_CONTRASENA`. Así se crean colecciones, validadores, índices y el administrador.

## Variables

| Variable | Uso |
|---|---|
| `NUTRIVIDA_ADMIN_CORREO` | Administrador ya creado. Si falta, `admin@nutrivida.demo` |
| `NUTRIVIDA_HASH_CUENTAS` | Hash BCrypt para las 24 cuentas. Si falta, se copia el del administrador |
| `APLICAR` | `SI` para escribir. Sin ella solo se simula |
| `CONFIRMAR_BASE` | Nombre de la base de destino; obligatorio para escribir |
| `MAESTRO` | Ruta de otro maestro. Por defecto, el de esta carpeta |
| `FECHA_CARGA` | Fecha que se toma como "hoy". Solo para pruebas |

La dirección de la base se entrega a `mongosh` y no se guarda en ningún archivo.

## Uso

Desde esta carpeta:

```bash
mongosh "$NUTRIVIDA_MONGO_URI" --file cargar-poblacion.js
APLICAR=SI CONFIRMAR_BASE=<base> mongosh "$NUTRIVIDA_MONGO_URI" --file cargar-poblacion.js
```

En PowerShell:

```powershell
mongosh $env:NUTRIVIDA_MONGO_URI --file cargar-poblacion.js
$env:APLICAR = 'SI'; $env:CONFIRMAR_BASE = '<base>'
mongosh $env:NUTRIVIDA_MONGO_URI --file cargar-poblacion.js
```

La primera orden muestra el servidor y la base de destino, cuántos documentos insertaría y si cumplen los validadores. Revisar ese resumen antes de aplicar.

Para usar una contraseña distinta de la del administrador:

```bash
NUTRIVIDA_HASH_CUENTAS="$(docker run --rm -i httpd:alpine htpasswd -niBC 10 x | cut -d: -f2)"
export NUTRIVIDA_HASH_CUENTAS
```

La orden espera la contraseña por la entrada estándar.

## Comportamiento

- **Fechas:** se desplazan en semanas completas desde `fechaReferencia`, conservando día y hora de Chile, para que las citas futuras sigan siendo futuras.
- **Repetición:** los identificadores son estables, así que una segunda ejecución no inserta nada y mantiene el mismo desplazamiento.
- **Protección:** si la base contiene usuarios, pacientes, citas, servicios o nutricionistas ajenos y la carga aún no se había hecho, se detiene.
- **No se cargan** auditorías, sesiones ni recordatorios: los genera la aplicación.

No se ha ejecutado contra MongoDB Atlas ni AWS. La validación previa usa la etapa `$documents`; comprobar que el plan de Atlas la admita antes de usarlo.
