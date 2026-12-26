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

Sans visage, les détails sont aussi comparés morceau par morceau : deux dessins posés sur la même table se
ressemblent dans l'ensemble, pas dans le détail. Il faut 55 % de morceaux communs, et 80 % pour parler de copie.
Sur des dessins de synthèse, deux dessins différents en ont au plus 48 %, le même repris à main levée au moins 63 %.

Deux captures d'écran ne vont ensemble que si elles sont identiques, à une horloge ou une icône près (moins de
0,5 % de l'image) : la suite d'un tableau a les mêmes lignes aux mêmes places, seuls les mots changent. Une capture
se reconnaît à son nom, ou au format PNG sans appareil photo.

Les copies d'une même image comptent pour une seule photo, représentée par le plus grand fichier. Une version
réduite (moins de 2 Mpx, au moins 4 fois plus petite) est une copie quelle que soit sa date : elle ne coupe donc
plus en deux la scène de son original.

Un bracketing d'exposition reste entier.

## 3. Choisir la meilleure

`Ranking` note chaque photo **par rapport aux autres de la scène** : un bébé qui dort ou des yeux
naturellement plissés ne pénalisent donc personne.

| Critère | Poids |
|---|---|
| Yeux ouverts (la personne la moins bien lotie compte) | 0,33 |
| Netteté des visages | 0,29 |
| Exposition | 0,12 |
| Sourire | 0,09 |
| Cadrage : visage, ou sujet, non coupé | 0,05 |
| Regard de face | 0,04 |
| Place du visage | 0,03 |
| Horizon | 0,03 |
| Définition | 0,02 |

Un critère illisible sur une seule photo de la scène est ignoré pour toutes, et son poids passe sur la netteté.
C'est le cas des visages, de l'horizon et du sujet.

Si une photo a au moins 4 fois moins de pixels qu'une autre, la définition pèse 0,15 et la netteté générale est
mesurée sur des versions de même taille : une image réduite paraît plus nette que son original.

### Composition

`Composition` mesure trois choses sur l'aperçu, sans modèle ni réseau :

- **Horizon** : angle de la plus longue ligne presque horizontale (transformée de Hough, ±12°), si elle couvre au
  moins un tiers de l'image. Il est comparé à la photo la plus droite de la scène : un mur vu de biais penche
  partout et ne coûte rien. En dessous d'un degré d'écart, rien n'est compté.
- **Sujet** : la plus grande zone dont la couleur tranche. Elle ne compte que si elle est la même sur toutes les
  photos et entière sur au moins une ; sinon c'est sans doute un morceau de décor.
- **Place du visage** : trop bas, collé en haut ou sur un côté. Au centre ou sur un tiers, c'est pareil : le style
  n'est pas jugé.

Son poids est faible exprès (0,11 avec des visages). Elle départage des photos presque égales, ne rattrape pas des
yeux fermés, et ne suffit jamais à elle seule à dire un retrait sûr.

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
publiés par Google (Apache 2.0), sans la bibliothèque habituelle, MediaPipe Tasks, qui envoie des statistiques
d'usage à Google.

`Network.kt` les exécute en Kotlin. Il remplace ONNX Runtime, soit 29 Mo de code natif pour une vingtaine
d'opérations simples ; les tests comparent leurs résultats. Les poids sont sur 16 bits, comme dans les fichiers de
Google, sans perte. Un visage prend 68 ms sur un Pixel 8 Pro, avec les mêmes valeurs qu'ONNX Runtime sur dix séries
réelles. C'est plus lent qu'en natif, mais seules les photos qui forment une série sont lues, et seulement leurs
visages principaux. Le journal donne le nombre de visages et le temps passé.

## Limites connues

- Poids et seuils choisis à la main, pas encore réglés sur de vraies photothèques.
- La lecture des yeux fermés est à confirmer sur de vraies photos.
- Un changement de pose ou d'expression sur un fond identique n'est pas vu comme « autre chose ».
- Une copie ancienne d'une photo déjà proposée au démarrage n'est plus montrée à côté d'elle : elle est gardée.
- « Le plus de semblables » se fonde sur les candidates, avant la comparaison des images.
- Composition : un horizon flou ou caché n'est pas trouvé, un sujet de la couleur du décor non plus. Seule l'image
  entière est jugée, pas l'équilibre ni l'arrière-plan.
- Les vidéos sont ignorées.
