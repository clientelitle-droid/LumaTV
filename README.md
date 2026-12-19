# Luma TV

Proyecto Android independiente desarrollado en Kotlin para móviles y Android TV.

## Objetivos
- Experiencia de navegación familiar: categorías, logos de canales y acceso directo al contenido.
- Identidad, nombre, icono y código propios.
- Interfaz adaptable a móvil y TV, con navegación por control remoto (D-pad).
- Importación y análisis de listas M3U.
- Revisión de canales duplicados y comprobación de disponibilidad antes de excluirlos.
- Preferencia por contenido en español, con revisión antes de aplicar cambios.
- Diagnóstico de conectividad/DNS al iniciar, una sola vez por apertura; sin modificar el DNS global del dispositivo.
- Reproducción eficiente, caché limitada y sin procesos permanentes innecesarios.

## Objetivo de tamaño y consumo
Tamaño deseado del APK: aproximadamente 30–40 MB; límite de proyecto: menos de 100 MB si las dependencias y formatos compatibles lo permiten. La prioridad es estabilidad, arranque rápido, uso moderado de RAM, CPU y batería. El tamaño final se verificará en los artefactos reales de compilación.

## Estado
**Base inicial en preparación.** Este repositorio todavía no contiene una versión completa ni un APK validado. Las funciones de importación M3U, reproducción, filtrado, navegación TV y pruebas se implementarán y verificarán por etapas.

## Compilación
El flujo de GitHub Actions compilará un APK de depuración para pruebas. No se publicará como versión estable hasta validar la instalación y reproducción en dispositivos reales.

## Privacidad y red
El diagnóstico de red será puntual y limitado. No habrá cambios de DNS del sistema ni escaneo persistente en segundo plano.