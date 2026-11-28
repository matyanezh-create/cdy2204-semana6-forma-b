# Sistema de reservas de eventos con tickets

CDY2204 · Experiencia 2 · Semana 6 · Forma B

API REST Spring Boot para generar reservas o ventas, exportar los tickets a un bucket privado, descargar por usuario o evento, modificar, eliminar y consultar estadísticas. El diseño de esta entrega usa un servicio Spring Boot en EC2, con persistencia H2 en volumen Docker para el laboratorio.

## Arranque y pruebas

Requiere Java 17 y Maven 3.9 para pruebas. Los tests ejercitan el flujo HTTP y la base H2; usan JWT de prueba e implementan S3 en memoria mediante un mock.

```sh
mvn -B test
cp .env.example .env
# Completar .env con Microsoft Entra y el bucket real antes del arranque
docker compose config --quiet
docker compose up -d --build
```

La configuración local publica 8080 solo en loopback. Para acceder a S3 fuera de EC2, el SDK debe tener una cadena de credenciales de AWS autorizada. La configuración EC2 de referencia usa el perfil de instancia e IMDSv2 con hop limit 2. Las credenciales nunca se incorporan en el repositorio ni en la imagen.

## Origen HTTPS y Gateway

En EC2, configurar Docker y Compose, asociar la instancia al rol autorizado y apuntar un dominio público a su IPv4 estable. Agregar `EC2_DOMAIN` al archivo `.env`. El grupo de seguridad permite 80/443 al proxy y SSH solo desde la IP de administración. Mantener cerrado 8080. Caddy solicita el certificado del dominio y publica los endpoints Spring sobre TLS.

```sh
docker compose -f compose.yml -f compose.ec2.yml up -d --build
docker compose -f compose.yml -f compose.ec2.yml ps
curl -i "https://$EC2_DOMAIN/api/eventos/demo/estadisticas"
```

El último comando usa una variable de shell. Exportarla o escribir el dominio explícitamente. El origen bloquea solicitudes sin token con 401. Crear el HTTP API con la plantilla `infra/gateway.json` desde CloudFormation si el laboratorio lo permite, o seguir el procedimiento manual en el Word. El parámetro Origin es el DNS HTTPS de EC2 sin barra final. El URL que debe usar Postman se obtiene en Outputs → Url o API Gateway → Stages → Invoke URL.

## Identidad y autorización

En Microsoft Entra ID (antes Azure AD) registrar una API de inquilino único con access tokens v2, el permiso delegado `Tickets.Access` y el rol de aplicación `Tickets.Admin` para usuarios. Crear una aplicación cliente Web para Postman, concederle el permiso delegado de la API y asignar el rol de la API al usuario administrador en Aplicaciones empresariales. La guía Word incluye emisores, valores de retorno y flujo OAuth 2.0.

Spring valida firma, emisor, expiración, audiencia, identidad y scope. El propietario se obtiene de `sub`. El administrador habilita acceso a descargas por evento, descargas de terceros y estadísticas. En Gateway, las siete rutas requieren scope `Tickets.Access`. El origen también valida el JWT en accesos directos.

| Método | Ruta | Permiso adicional |
|---|---|---|
| POST | /api/tickets | Usuario autenticado |
| PUT | /api/tickets/{id}/archivo | Propietario o administrador |
| GET | /api/tickets/descarga/usuarios/{usuario} | Propietario o administrador. Usar me para la cuenta actual |
| GET | /api/tickets/descarga/eventos/{evento} | Administrador |
| PUT | /api/tickets/{id} | Propietario o administrador |
| DELETE | /api/tickets/{id} | Propietario o administrador |
| GET | /api/eventos/{evento}/estadisticas | Administrador |

## Datos y demostración

El cuerpo de creación contiene evento, titular, asiento, estado y precioClp. El identificador de evento es una referencia externa (sin catálogo de eventos). El asiento es único dentro de cada evento. Solo existen los estados RESERVADO y VENDIDO. El precio se expresa en pesos chilenos enteros. Las estadísticas cuentan tickets activos y no representan contabilidad histórica. Las descargas generan ZIP con hasta 100 tickets vigentes. Al editar, volver a subir para publicar el nuevo JSON. Eliminar borra el objeto y el registro; reintentar si AWS falla.

Importar `postman/Semana6.postman_collection.json`, configurar el URL de Gateway y autenticar ambas cuentas. Ejecutar en orden con un evento nuevo y una cuenta normal reservada para la demostración, sin archivos vigentes de otras pruebas. Verificar los ZIP con Save Response to File. Registrar las evidencias reales y grabar en Teams siguiendo el guion del Word.

