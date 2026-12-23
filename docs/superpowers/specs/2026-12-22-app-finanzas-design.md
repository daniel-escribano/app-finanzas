# App de finanzas: diseño

Sustituye la hoja "Finanzas". Android nativo (Kotlin + Compose), datos solo en el móvil. APK generado por GitHub Actions.

No objetivos: sincronización, nube, conexión bancaria, iPhone.

## Reglas
- Ciclo del 28 al 27; "2026/12" = 28 dic – 27 ene. Primer ciclo: 2026/12.
- Ingreso 1.300, ahorro 800, tope de gasto = ingreso − ahorro = 500. Lo no repartido en categorías es "Sin asignar".
- Saldo inicial 15.900. Ingreso previsto del primer ciclo: 5.400.
- Las nóminas registradas sustituyen al ingreso previsto de su ciclo. Los demás ingresos se suman.
- Una nómina fechada del día 20 al 27 cuenta por defecto en el ciclo siguiente (editable).
- Ciclos empezados sin nómina registrada usan el ingreso previsto.
- "Colchón / Extraordinario" baja el saldo pero no consume el tope mensual.
- Movimientos de ciclos anteriores al inicio se guardan pero no cuentan (el saldo inicial ya los incluye).

- Coche y Regalos son categorías fijas con seguimiento aparte (en Desglose). Regalos sale por defecto del ahorro (colchón); Coche, del mes.

## Revisión con Trade Republic
Desde Gastos se abre el CSV de "Exportar transacciones". Se comparan cargos de tarjeta, transferencias y domiciliaciones con los gastos (±3 días). Se marca: falta en la app, importe distinto, en la app pero no en el banco, devoluciones y líneas ilegibles. El CSV no se guarda.

## Ampliación
- El ciclo empieza el día en que entra la nómina (ventana −10/+7 sobre el día habitual).
- Inversiones: compras, ventas, dividendos e intereses del CSV de Trade Republic, a coste (sin cotizaciones). Forman parte del saldo.
- Extracto de Ruralvia (XLSX o CSV): importa gastos e ingresos con vista previa; desmarca traspasos propios y lo ya apuntado. Bizum, transferencias recibidas y devoluciones son "Reembolso": restan del gasto del ciclo (no por categoría). Con los dos ficheros calcula el saldo inicial: cuenta + efectivo en Trade Republic + invertido, la víspera del primer ciclo.

## Pantallas
Inicio, Movimientos, Desglose, Anual, Viajes, Ajustes (cifras, categorías, exportar/importar).

## Enfoques
- Kotlin + Compose (elegido). Flutter solo compensa con iPhone. Web descartada: se pidió nativa.
- Compilar en GitHub Actions (elegido) frente a compilar en el chat: más duradero.

## Datos
Un único JSON local (el mismo formato que la copia). Si está corrupto no se sobrescribe. La clave de firma vive en el repositorio privado.
