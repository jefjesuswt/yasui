# ADR 0002 — Puntaje: Jev decide, la app solo amortigua la duda

- Estado: aceptado
- Fecha: 2026-10-26

## Contexto

Cada anuncio que el agente muestra lleva un puntaje de 1 a 10. Lo calcula
Jev (`jev-1.13`, por OpenCode) con una sola llamada por anuncio y dos
preguntas (`JevScorer`):

- `fit` (tipo `score`, criterios "1".."10"): qué tan buen match y buena oferta
  es para lo que se pidió. `score` es el índice 0-based ponderado por
  probabilidad, así que el crudo es `score + 1`. Trae `confidence`.
- `relevant` (tipo `noul`): probabilidad de que sea el producto completo
  pedido y no una pieza, accesorio u otra cosa.

Jev ya recibe precio, envío, condición, feedback del vendedor y specs
extraídas. Una fórmula que vuelva a sumar precio o vendedor los contaría dos
veces.

## Decisión

El rating es el crudo de Jev, con dos ajustes (`ScoreWeights.adjust`, en
`domain/Scorer.kt`):

1. Confianza: `sure = min(1, confidence / 0.5)`;
   `trusted = 5.5 + (crudo - 5.5) * sure`. Con confianza baja el rating se
   acerca al neutro. Sin confianza en la respuesta no se castiga.
2. Relevancia: `fits = min(1, relevant / 0.5)`;
   `rating = 1 + (trusted - 1) * fits`. Un anuncio dudoso baja hacia 1.

Por encima de ambos umbrales el rating no cambia. Además, `relevant < 0.15`
marca el anuncio como descartado (`AiScore.irrelevant`): la tarjeta lo dice y
usa el color de error.

## Consecuencias

- Los umbrales salen de una sola captura real (confianza 0.56 en una respuesta
  clara, probabilidades 0.39 y 0.3 en los dos niveles de arriba). Hay que
  recalibrar con más respuestas antes de exponerlos en Ajustes.
- Los chats guardados antes de este cambio conservan su rating crudo; no se
  recalcula.
- Laya (ONNX en el teléfono) implementará `Scorer`; su rating crudo debe pasar
  por el mismo `ScoreWeights`.
