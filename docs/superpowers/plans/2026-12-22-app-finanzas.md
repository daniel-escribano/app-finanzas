# Plan de implementación
Spec: ../specs/2026-12-22-app-finanzas-design.md

1. `core` (Kotlin puro): modelo, ciclos, importes, resúmenes, con tests.
2. `app`: almacenamiento JSON con copia de seguridad, con tests.
3. `app`: pantallas Compose.
4. CI: tests, APK firmado y release.

Casos a vigilar: día 27/28 y cambio de año; importes "5.469,56" o inválidos; importación corrupta no borra datos; categoría borrada con gastos; nómina no contada dos veces.
