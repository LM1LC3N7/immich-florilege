# Le moteur de tri

Module `engine`, en Kotlin pur. Il propose, il n'applique jamais rien.

## 1. Repérer les candidates (sans rien télécharger)

`Candidates` lit seulement les métadonnées et le *thumbhash* (aperçu d'environ 25 octets envoyé par Immich) :

- photos prises à moins de 5 minutes d'écart et d'aspect proche ;
- photos au *thumbhash* presque identique, quelle que soit la date (copies reçues par messagerie) ;
- groupes de doublons déjà trouvés par Immich.

La comparaison commence dès les premières photos connues, pendant que la liste complète se charge : les 250 plus
récentes, ou 100 photos autour de 5 dates au hasard en mode « Surprise ». Un groupe au bord de cette première
liste attend la suite, pour ne pas couper une rafale. Une fois la liste complète, les groupes sont recalculés
(copies à d'autres dates, doublons d'Immich) et remis dans l'ordre choisi.

Sont écartés : les piles déjà faites, les panoramas, les paires RAW + JPEG.

## 2. Séparer ce qui raconte autre chose

`Grouping` compare les aperçus. Une photo n'entre dans une scène que si elle ressemble à **toutes** les
autres. Deux photos restent séparées si changent : le contenu, le moment (plus de 10 minutes), le format,
les personnes, le cadrage (taille du visage ou focale × 1,5), le lieu (150 m) ou le texte visible.

Un bracketing d'exposition reste entier.

## 3. Choisir la meilleure

`Ranking` note chaque photo **par rapport aux autres de la scène** : un bébé qui dort ou des yeux
naturellement plissés ne pénalisent donc personne.

| Critère | Poids |
|---|---|
| Yeux ouverts (la personne la moins bien lotie compte) | 0,35 |
| Netteté des visages | 0,30 |
| Exposition | 0,12 |
| Sourire | 0,10 |
| Regard de face | 0,05 |
| Visage non coupé | 0,05 |
| Définition | 0,03 |

Sans visage lisible sur toutes les photos, le poids des visages passe sur la netteté générale.

Un retrait n'est dit sûr que si l'écart atteint 0,08 **et** qu'une raison claire existe. Les
favoris, les photos notées et les retouches ne sont jamais proposés. Une photo illisible non plus.

| Confiance | Sens |
|---|---|
| `SURE` | copies d'une même image |
| `LIKELY` | une photo nettement meilleure, avec sa raison |
| `UNSURE` | pas de gagnante nette |

**Une photo est toujours choisie** (`Advice.chosen`), même quand les autres sont très proches : c'est ce que garde
un simple OK. L'écran signale alors « Choix serré ». Restent en plus les favoris, les photos notées ou retouchées
et les séries d'expositions. Les retraits sûrs (`remove`) restent distingués dans les résultats.

Chaque photo garde son détail (`Detail`) : verdict et points par critère, affichables dans l'application et
présents dans les résultats envoyés.

## 4. Lire les visages

Immich dit où sont les visages. Le module `faces` y lit les yeux et le sourire avec deux petits modèles
publiés par Google (Apache 2.0), exécutés par ONNX Runtime. MediaPipe Tasks, la bibliothèque habituelle,
est évitée car elle envoie des statistiques d'usage à Google. ONNX Runtime reste en 1.28.0 : à partir de la
1.29.0, sa version Android en envoie à Microsoft.

## Limites connues

- Poids et seuils choisis à la main, pas encore réglés sur de vraies photothèques.
- La lecture des yeux fermés est à confirmer sur de vraies photos.
- Un changement de pose ou d'expression sur un fond identique n'est pas vu comme « autre chose ».
- Une copie ancienne d'une photo déjà proposée au démarrage n'est plus montrée à côté d'elle : elle est gardée.
- « Le plus de semblables » se fonde sur les candidates, avant la comparaison des images.
- La composition compte peu : visage coupé par le bord et regard de face. Ni l'horizon, ni la place du sujet, ni un
  sujet coupé autre qu'un visage ne sont mesurés.
- Les vidéos sont ignorées.
