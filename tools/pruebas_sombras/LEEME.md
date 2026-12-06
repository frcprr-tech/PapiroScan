# Pruebas de «Quitar sombras»

Documentos **sintéticos** (generados aquí, sin fotos reales) con sombras conocidas: dura (celular o
mano, borde nítido y tinte azul), suave (degradado) y mixta. Se compara la foto, el método anterior
(`algos.old`), el prototipo nuevo (`algos.new`) y la réplica paso a paso de `ShadowRemover.kt`
(`mirror.remove`) contra el documento original.

    python3 eval.py      # métricas: variación del papel, contraste, error medio, logo y bloque oscuro
    python3 tune.py      # error en el borde de la sombra dura

Resultados (sombra dura): error en el borde 56,6 → 15,2; variación del papel 21,4 → 5,6;
bloque oscuro 139 → 63 (original 80). Sin sombra, el bloque oscuro queda en 85 (antes 143).
