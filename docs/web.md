# La version web (essai)

Pour un iPhone, un ordinateur ou un téléphone Android, avec un Immich à la maison. La page s'ouvre dans le navigateur et montre
**les mêmes écrans que sur Android** : ce sont les mêmes fichiers Kotlin, pris dans `app` au moment de la construction. Rien à payer à
Apple, et ni Mac ni App Store. Sur Android, l'application reste plus rapide et en fait plus.

C'est un **essai**. Il met à la corbeille d'Immich ce qui n'est pas gardé, comme l'application, ou ne change rien quand la corbeille est
éteinte dans les options. La CI le construit, sans l'ouvrir dans un navigateur.

Deux façons de l'installer, avec le même code :

| | [À côté d'Immich](#lessayer) | [Sur GitHub Pages](#sur-github-pages) |
|---|---|---|
| Ce qui donne la page | un petit nginx à la maison | n'importe quel site de fichiers |
| Adresse d'Immich | connue du petit nginx | écrite par la personne |
| Immich en `http://` à la maison | oui | non : le navigateur exige `https://` |
| À changer sur Immich | rien | son proxy doit autoriser cette page |
| Page ouverte sans Internet | oui | non |
| Corbeille | oui | non : elle montre seulement ce qui serait gardé |

## Ce qui marche, ce qui manque

| Marche | Manque |
|---|---|
| Connexion par mot de passe ou clé | SSO d'Immich |
| Recherche des séries, visages, choix proposé | Copies restées sur le téléphone : une page ne les voit pas |
| Corbeille, étiquette, reprise d'une photo | Lien vers une photo dans Immich |
| OK, corrections, annuler, trophées, visiteurs | Ménage, vidéos, mois par mois |
| Albums, périodes, ordre, options, français et anglais | Première recherche quand la page est fermée, préparation pendant la charge |
| « Voir dans Immich » sur GitHub Pages seulement | Scores de la famille, chiffres gardés dans Immich |
| Reprise du tri après fermeture, total des photos déjà triées avec l'application | Mode sans Immich : impossible, une page ne voit pas les photos du téléphone |

En `http://`, le navigateur interdit à la page de lire le presse-papiers : coller une clé peut échouer, le mot de passe se tape.
Sur un ordinateur, Échap fait comme le bouton retour. Un bouton qui ne fait rien ici le dit. Le tri est gardé par le navigateur :
l'effacer (données de Safari) l'oublie.

### Très lent : le JIT est coupé

Certains navigateurs ne compilent pas la page et l'interprètent : Vanadium (GrapheneOS) le fait par défaut, pour la sécurité. La page
mesure un petit calcul à l'ouverture et, dans ce cas, dit d'autoriser « JIT » dans les réglages du site. Elle ne peut pas le faire
elle-même. Elle mesure jusqu'à 20 fois et se contente d'une réponse rapide : un
ordinateur très occupé paraît lent aussi. L'autoriser rend un peu de surface d'attaque à cette seule page.

| Même ordinateur, 36 photos | Compilé | Interprété |
|---|---|---|
| Première série | 1,3 s | 36 s |
| Comparer une photo | 39 ms | 4 300 ms |
| Décoder une photo | 113 ms | 4 800 ms |
| Lire un visage | 82 ms | 1 450 ms |
| Lire 250 photos de la liste | 46 ms | 1 060 ms |
| Petit calcul de la mesure (message au-delà de 20 ms) | 0,4 à 3 ms | 24 à 41 ms |

Mesuré avec Edge, le seul navigateur d'ordinateur qui a cet interpréteur (`--js-flags=--jitless,--wasm-jitless`) ; la liste compilée,
avec Chromium. Avec un demi-cœur pour tout le navigateur, mais compilé : première série en 6,2 s, et pas de message.

## L'essayer

Il faut Java 21, Rust avec la cible `wasm32-unknown-unknown`, et Docker. Sur l'ordinateur qui héberge Immich, ou un autre de la maison :

```bash
cd web && ../gradlew -p . site
```

```bash
cd web/server && IMMICH_URL=http://192.168.1.20:2283 SITE=../build/site docker compose up -d
```

Ou tout dans une image, sans Java ni Rust sur la machine (environ 3 min et 5 Go de mémoire sur 4 cœurs ;
si Maven Central refuse avec « 429 », relancer : ce qui est déjà téléchargé est gardé) :

```bash
docker build -f web/server/Dockerfile -t florilege-web .
```

`IMMICH_URL` est l'adresse d'Immich vue depuis ce conteneur : `localhost` y désignerait le conteneur lui-même. La page est ensuite
à `http://<cet ordinateur>:2284`.

Sur l'iPhone (**iOS 18.2 ou plus**) : ouvrir l'adresse dans Safari, puis Partager > Sur l'écran d'accueil. Ajouter `?times` à
l'adresse montre les temps de lecture en bas de l'écran : c'est ce qu'il faut relever sur un iPhone prêté.

La clé créée s'appelle « Florilège - web - … » dans Immich. Se déconnecter l'oublie dans le navigateur ; la supprimer se fait dans Immich.

## La corbeille

Le code est celui d'Android (`Trash`, `Sending`), avec ses garde-fous : chaque photo est regardée de nouveau juste avant, une série dont
la photo gardée a disparu reste entière, et ce qui n'est pas encore fait est gardé puis repris.

- **Allumée dès la connexion**, comme dans l'application. Une page déjà connectée quand elle ne savait que lire reste ainsi : l'allumer se
  fait dans les options, et demande de se reconnecter une fois, pour une clé qui en a le droit.
- Ce qui a été trié pendant l'essai ne part que si la personne le demande, dans les options.
- **Jamais de suppression définitive** : dans Immich, c'est la même demande, avec `force`. nginx ne laisse passer que celle de la page, mot
  pour mot, et vide toutes les autres. Il refuse aussi de vider la corbeille.
- **Un seul onglet écrit**, le dernier ouvert. Sinon l'ancien, qui ne sait pas ce qui a été annulé ailleurs, le remettrait à la corbeille.
  Il le dit dès qu'on y touche.
- « Annuler le dernier OK » marche encore après la fermeture de la page, le jour même.

## Sur GitHub Pages

Une page servie par GitHub, et la personne écrit l'adresse de son Immich. GitHub ne reçoit ni photo, ni adresse, ni mot de passe : la page
parle directement à Immich.

1. Une fois : Settings > Pages > Source : **GitHub Actions**.
2. Actions > **Web page** > Run workflow. La page est à `https://lm1lc3n7.github.io/immich-florilege/`. Une copie du dépôt a la sienne.
3. **Immich doit accepter cette page.** Un navigateur interdit à un site d'en lire un autre sans son accord, et Immich n'a pas de réglage pour
   cela (vérifié sur la 4.0.1) : l'accord se donne dans le proxy placé devant lui, seulement pour ce site.

nginx, dans le `location` qui mène à Immich (`map` va dans `http`) :

```nginx
map $http_origin $florilege {
    default "";
    "https://lm1lc3n7.github.io" $http_origin;
}

location /api/ {
    # ... les lignes proxy_... déjà là pour Immich ...
    add_header Access-Control-Allow-Origin $florilege always;
    add_header Access-Control-Allow-Methods "GET, POST, DELETE" always;
    add_header Access-Control-Allow-Headers "authorization, x-api-key, content-type" always;
    add_header Access-Control-Max-Age 600 always;
    add_header Vary Origin always;
    if ($request_method = OPTIONS) {
        return 204;
    }
}
```

Caddy :

```caddy
photos.exemple.fr {
	@florilege {
		header Origin https://lm1lc3n7.github.io
		path /api/*
	}
	header @florilege {
		Access-Control-Allow-Origin https://lm1lc3n7.github.io
		Access-Control-Allow-Methods "GET, POST, DELETE"
		Access-Control-Allow-Headers "authorization, x-api-key, content-type"
		Access-Control-Max-Age 600
		Vary Origin
	}
	@ask {
		method OPTIONS
		header Origin https://lm1lc3n7.github.io
		path /api/*
	}
	respond @ask 204
	reverse_proxy immich-server:2283
}
```

Traefik (pas essayé), à ajouter aux `middlewares` de la route d'Immich :

```yaml
- traefik.http.middlewares.florilege.headers.accesscontrolalloworiginlist=https://lm1lc3n7.github.io
- traefik.http.middlewares.florilege.headers.accesscontrolallowmethods=GET,POST,DELETE
- traefik.http.middlewares.florilege.headers.accesscontrolallowheaders=authorization,x-api-key,content-type
- traefik.http.middlewares.florilege.headers.accesscontrolmaxage=600
- traefik.http.middlewares.florilege.headers.addvaryheader=true
```

Ne jamais mettre `*`, ni ajouter `Access-Control-Allow-Credentials`. Sans clé, la page autorisée ne peut rien lire.

À savoir avant de choisir cette façon :

- Qui contrôle le compte GitHub contrôle la page, donc ce qu'elle fait du mot de passe que l'on y tape. Pour sa famille, préférer la page
  à côté d'Immich, ou sa propre copie du dépôt.
- Tous les sites `lm1lc3n7.github.io/...` d'un même compte partagent la mémoire du navigateur, où est la clé.
- C'est pourquoi la page n'y demande qu'une clé **en lecture seule**, sans corbeille : là, aucun nginx ne refuserait une suppression
  définitive.
- Les règles de sécurité de la page sont dans son HTML, faute de serveur pour les donner. Elles y sont moins fortes : le worker n'y est pas
  soumis, et n'importe quelle adresse en `https://` est permise, puisque celle d'Immich n'est pas connue d'avance.
- Un Immich derrière un SSO de proxy (oauth2-proxy) ne marche pas ainsi : son cookie ne va pas à une autre page.

Pour essayer les fichiers ailleurs : `cd web && ../gradlew -p . pages`, puis `web/build/pages`.

## Derrière une connexion (SSO)

La page peut être placée derrière un proxy qui demande de se connecter d'abord (oauth2-proxy, par exemple). C'est une porte **en plus** : on
se connecte ensuite à Immich comme d'habitude.

- Protéger **tout** le site, `/api` compris, et ne publier aucun port qui contourne le proxy.
- Le proxy doit laisser passer `Authorization` et `x-api-key` tels quels, et répondre 401 (ou une redirection) à `/api` sans session.
- La page envoie le cookie du proxy avec chaque appel ; nginx le retire avant Immich.
- Session expirée : nginx marque ses réponses (`X-Florilege`). Un refus sans cette marque vient du proxy : la page garde la clé et le tri, et
  propose de se rouvrir. Les corrections de la série affichée sont gardées aussi.
- `/health` répond sans interroger Immich.
- Pas encore vérifié : l'icône et la connexion d'une page ajoutée à l'écran d'accueil d'un iPhone, qui peut avoir ses propres cookies.

## Comment c'est fait

```
Safari ── page (Compose, écrans d'Android) ── nginx ── Immich
             └─ worker (moteur, API, visages en Rust)
```

- `web/` est une construction Gradle **à part** : l'application Android, ses dépendances et sa CI ne la voient pas.
- `TakeShared` (`web/buildSrc`) copie les fichiers d'Android et y change quelques lignes, par des règles écrites dans les
  `build.gradle.kts`. **Une règle qui ne trouve plus rien arrête la construction** : après un changement d'Android, elle dit où regarder.
- `web/core` : moteur et API. Les appels d'Android qui attendent y deviennent `suspend`. Les noms de Java et d'Android qui manquent sont
  dans les dossiers `java` et `android`, réduits à ce qui sert.
- `web/worker` : le vrai `Simulation`, dans un Web Worker, pour que l'écran ne se fige pas.
- `web/faces` : les deux modèles de visage en Rust, sans aucune dépendance. Il refait `Network.kt`, trop lent en Kotlin/Wasm.
- `web/ui` : les écrans d'Android et `Model`, qui remplace `TriViewModel` pour ce que fait l'essai.
- `Place.kt` (`web/ui`) dit si l'adresse d'Immich est à demander, d'après une ligne de `index.html` que la tâche `pages` change.
- `web/site` : la page. `web/server` : nginx, qui donne la page et passe les demandes à Immich (un navigateur refuse qu'une page parle
  directement à un autre serveur).

## Sécurité et vie privée

- L'image est celle de nginx, version stable, lancée sans root (`user` dans `compose.yml`, `USER` dans le `Dockerfile`). Celle faite pour cela,
  `nginx-unprivileged`, a attendu plus de deux mois des corrections de sécurité. **La version est écrite à deux endroits**, à changer ensemble.
- nginx ne laisse passer que les demandes utiles : lire, se connecter, créer et supprimer la clé, étiqueter, mettre à la corbeille et en
  reprendre, ajouter à un album la photo qui en remplace une autre. Toute autre est refusée, même si la page se trompait.
- nginx ne regarde pas quels droits sont demandés à la création d'une clé : c'est la page qui n'en demande que le nécessaire. Une page
  modifiée pourrait en créer une plus forte. Elle ne servirait à rien ici, où seules ces routes passent, mais elle marcherait
  directement sur Immich.
- La clé est gardée dans le navigateur, **sans coffre** : une page n'a pas celui du téléphone. Corbeille allumée, elle permet de supprimer
  des photos, et sert aussi directement sur Immich, sans la barrière de nginx. Sur un ordinateur partagé, changer de compte après usage
  et supprimer la clé dans Immich, ou laisser la corbeille éteinte. Le mot de passe n'est ni gardé ni écrit dans un journal. En `http://`, la page
  refuse de se connecter hors d'une adresse de la maison.
- Rien ne part ailleurs : Compose demande à Google les dessins qui lui manquent (✓, trophées). Ils sont dans `emoji.ttf` et `symbols.ttf`,
  et la règle de sécurité de la page (`Content-Security-Policy`) bloque toute autre adresse.
- À côté d'Immich, pas de « Voir dans Immich » sur un souvenir : la page ne connaît que l'adresse du petit serveur.
- Aucune photo n'est écrite sur le téléphone (`no-store`).
- Pas de webpack ni de npm. `@js-joda/core`, demandé par Compose pour le fuseau horaire, est remplacé par `joda.mjs` (4 lignes).
- Dépendances vérifiées par empreinte : `web/gradle/verification-metadata.xml`, comme pour Android.

## Mesures

Sur le serveur de développement, dans Chromium **sans carte graphique**, 36 photos d'essai d'un vrai Immich 4.0.1. Ce ne sont pas les
temps d'un iPhone.

| Mesure | Temps |
|---|---|
| Première série | 0,8 à 1,6 s |
| Par photo : téléchargement | 53 à 119 ms |
| Par photo : décodage | 92 à 210 ms |
| Par photo : comparaison | 36 à 43 ms |
| Par visage | 83 à 86 ms |
| Premier chargement de la page | environ 8 Mo compressés |

Calcul principal d'un visage, seul : 100 à 115 ms en Kotlin/Wasm, 15 à 17 ms en Rust avec SIMD. C'est la seule partie en Rust.

## Vérifier

```bash
cd web/faces && cargo test && cargo clippy --all-targets -- -D warnings
```

En essayant la page avec un robot, taper avec 30 ms par touche : sans délai, Compose inverse parfois des lettres. À vitesse humaine, jamais
vu.

`cargo test` compare les visages aux valeurs données par le Kotlin d'Android. `./gradlew spotlessCheck` à la racine relit aussi les
fichiers Kotlin de `web`. Il n'y a pas encore de test automatique des écrans web : ils ont été parcourus à la main dans Chromium, en
taille iPhone 15.

Un trophée ou un signe nouveau demande de refaire `emoji.ttf` avec fontTools, depuis Noto Color Emoji (licence OFL, `fonts-OFL.txt`) :

```bash
pyftsubset NotoColorEmoji-Regular.ttf --unicodes=1F331,1F388 --drop-tables+=SVG --output-file=web/site/emoji.ttf
```

## Ce qui décidera de la suite

1. Essai sur un ordinateur : bon. Sur Android sans JIT : bien trop lent, d'où le message ; à refaire avec le JIT.
2. **Essai sur un vrai iPhone** : saisie du mot de passe, glisser les photos, retour, fluidité, mémoire avec une grande photothèque,
   temps de `?times`. Rien de cela n'est encore vérifié.
3. Corbeille : faite, à essayer sur une vraie photothèque. Ensuite : ménage, SSO d'Immich, image publiée, test automatique des écrans.
4. Compose pour le web est encore en bêta : à surveiller à chaque version.
