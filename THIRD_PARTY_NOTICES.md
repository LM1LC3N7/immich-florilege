# Composants tiers

| Composant | Licence | Usage |
|---|---|---|
| MediaPipe Face Landmarker, modèles `face_landmarks_detector` et `face_blendshapes` (Google) | Apache 2.0 | Yeux et sourire. Modifiés : convertis en ONNX, poids gardés sur 16 bits, par `scripts/dev/convert-models.sh`, exécutés par `Network.kt` |
| ONNX Runtime (Microsoft) 1.28.0 | MIT | Tests seulement : référence pour vérifier `Network.kt`. Absent de l'application |
| AndroidX, Jetpack Compose (Google) | Apache 2.0 | Interface |
| Kotlin, kotlinx.serialization, kotlinx.coroutines (JetBrains) | Apache 2.0 | Langage |
| ThumbHash (© 2023 Evan Wallace) | MIT | Format des aperçus, lecture réécrite |
| Logo d'Immich (projet Immich) | AGPL 3.0 | Fleur visible dans les anciennes maquettes (`docs/maquettes`), plus dans l'application. Application indépendante, non approuvée par Immich |
| Badge d'Obtainium (Imran Remtulla) | GPL 3.0 | README seulement (`docs/obtainium.png`), marges retirées |
| Material Icons (Google) | Apache 2.0 | Icônes des boutons |

Textes complets, à joindre à toute copie de l'application :

- Apache 2.0 : [licenses/Apache-2.0.txt](licenses/Apache-2.0.txt)
- MIT de ThumbHash, avec sa mention de droits : [licenses/ThumbHash-MIT.txt](licenses/ThumbHash-MIT.txt)

## Photos des captures d'écran

Dans `docs/captures`, et donc dans les README. Elles ne sont pas dans l'application. Crédit : NASA, centre spatial Kennedy. Les
images de la NASA sont en général libres de droits ([conditions](https://www.nasa.gov/nasa-brand-center/images-and-media/)) ; leur
emploi ici ne veut pas dire que la NASA approuve Florilège.

| Fichier | Image d'origine | Auteur |
|---|---|---|
| `flower-1.jpg` | [KSC-20230613-PH-FMX01-0222](https://images.nasa.gov/details/KSC-20230613-PH-FMX01-0222) | NASA/Frank Michaux |
| `flower-2.jpg` | La même, recadrée et rendue floue pour l'exemple | NASA/Frank Michaux |
| `flower-3.jpg` | La même, penchée et assombrie pour l'exemple | NASA/Frank Michaux |
| `sunset-1.jpg` | [KSC-20200715-PH-JBS01_0019](https://images.nasa.gov/details/KSC-20200715-PH-JBS01_0019) | NASA/Ben Smegelsky |
| `sunset-2.jpg` | [KSC-20200715-PH-JBS01_0016](https://images.nasa.gov/details/KSC-20200715-PH-JBS01_0016) | NASA/Ben Smegelsky |
| `butterfly-1.jpg` | [KSC-20190411-PH_ILW01_0075](https://images.nasa.gov/details/KSC-20190411-PH_ILW01_0075) | NASA/Isaac Watson |
| `butterfly-2.jpg` | [KSC-20190411-PH_ILW01_0073](https://images.nasa.gov/details/KSC-20190411-PH_ILW01_0073) | NASA/Isaac Watson |

Les notes affichées sur les captures sont des exemples, et le prénom est inventé.
