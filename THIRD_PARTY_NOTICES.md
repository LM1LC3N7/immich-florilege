# Composants tiers

| Composant | Licence | Usage |
|---|---|---|
| MediaPipe Face Landmarker, modèles `face_landmarks_detector` et `face_blendshapes` (Google) | Apache 2.0 | Yeux et sourire. Convertis en ONNX par `scripts/dev/convert-models.sh`, exécutés par `Network.kt` |
| ONNX Runtime (Microsoft) 1.28.0 | MIT | Tests seulement : référence pour vérifier `Network.kt`. Absent de l'application |
| AndroidX, Jetpack Compose (Google) | Apache 2.0 | Interface |
| Kotlin, kotlinx.serialization, kotlinx.coroutines (JetBrains) | Apache 2.0 | Langage |
| ThumbHash (Evan Wallace) | MIT | Format des aperçus, lecture réécrite |
| Logo d'Immich (projet Immich) | AGPL 3.0 | Fleur visible dans les anciennes maquettes (`docs/maquettes`), plus dans l'application. Application indépendante, non approuvée par Immich |
| Material Icons (Google) | Apache 2.0 | Icônes des boutons |
