# Luma TV

Proyecto Android independiente desarrollado en Kotlin para móviles y Android TV.

## Enfoque de LumaTV
- Catálogo Wiwy Chile como fuente inicial.
- Canales organizados por categorías, con búsqueda y logos.
- Ficha de canal para copiar o compartir el enlace.
- Importación de listas M3U/M3U8 y configuración JSON.
- Interfaz adaptable a móvil y TV, con navegación por control remoto (D-pad).
- Se conservan los canales y categorías de todos los idiomas que entregue la fuente; no se descartan silenciosamente entradas por idioma.
- Identidad, nombre, icono y paquete propios.

## Separación de proyectos
LumaTV se concentra en catálogo, categorías y navegación. El motor de reproducción y sus mejoras de compatibilidad se desarrollan en PlayerOne (Glow Teddy), en un repositorio separado. No se mezclan paquetes, firmas ni datos de ambas aplicaciones.

## Fuente del catálogo
Configuración inicial:
`https://wiwyxuper-jrflix-config.pages.dev/tv/jrflix-chile.json`

El lector admite canales JSON estructurados y fuentes M3U/M3U8 referenciadas desde la configuración. La estructura real del servicio se valida en la compilación y, posteriormente, con una ejecución conectada. Si el servidor no está disponible, se muestra el estado y se permite importar una lista manualmente.

## Objetivo de tamaño y consumo
Prioridad en arranque rápido, uso moderado de RAM, CPU y batería. El reproductor Media3/FFmpeg no forma parte de LumaTV para evitar duplicar el motor de PlayerOne.

## Compilación y validación
GitHub Actions ejecuta pruebas unitarias, genera el APK y verifica paquete, versión mínima y certificado de firma. La compilación correcta no sustituye la prueba de carga real del catálogo ni la instalación en un dispositivo.
