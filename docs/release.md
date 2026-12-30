# Publier une version

Les versions sortent uniquement par le workflow **Release** (Actions > Release > Run workflow, puis patch, minor ou
major). Il incrémente `version.properties`, range la partie `## [Unreleased]` de `CHANGELOG.md` sous la nouvelle
version, teste, compile et signe l'APK, pousse l'étiquette `vX.Y.Z` et publie `florilege-X.Y.Z.apk`.

Depuis le 29 décembre 2026, une version publiée est **immuable** (Settings > General > Releases) : ni son APK ni son étiquette ne peuvent
plus changer. Un défaut se corrige par une nouvelle version.

## Essayer une version avant tout le monde

Règle depuis le 30 décembre 2026 : une version part **pour tout le monde**, sauf demande contraire de la personne. Petits ajouts et
corrections compris. La pré-version est réservée à une nouvelle fonction qui risque de manquer de finition ou de tests.

1. Lancer le workflow Release en cochant « To try first ». La version est publiée sur GitHub, marquée « Pre-release » et signée
   avec la vraie clé, mais aucun téléphone ne la propose : l'application demande la dernière release, et GitHub n'y compte jamais une
   pré-version. Obtainium les ignore aussi, sauf si on lui demande le contraire.
2. Sur son téléphone, télécharger `florilege-X.Y.Z.apk` depuis la page de cette version et l'ouvrir. Elle remplace la version
   installée, sans rien perdre. Android ne permet pas de revenir à la précédente sans désinstaller.
3. Selon le résultat :
   - **tout va bien** : sur la page de la version, « Edit », décocher « Set as a pre-release », cocher « Set as the latest release ».
     Le même APK, déjà essayé, est alors proposé à tout le monde. L'immuabilité le permet : elle ne bloque que l'APK et l'étiquette ;
   - **un défaut** : ne rien toucher, corriger, puis publier la version suivante. Personne d'autre n'aura vu celle-ci.

## À faire une seule fois

1. **Garder le dépôt public.** L'application n'a pas d'accès GitHub, et ne doit pas en contenir : dans un dépôt privé, elle ne
   trouverait aucune mise à jour.
2. **Fusionner le travail dans `main`** : GitHub ne montre le workflow Release que s'il est sur cette branche.
3. **Réserver la clé à `main`** : Settings > Environments, créer `release`, puis « Selected branches » avec `main` seulement.
   Sans cela, un workflow lancé depuis n'importe quelle branche pourrait lire la clé.
4. **Créer la clé de signature** et la confier à GitHub, sur son propre ordinateur (il faut `keytool`, `openssl`, `gh` et
   `apksigner`, qui vient avec les outils Android) :

   ```bash
   scripts/release/setup-signing.sh ~/florilege-key
   ```

   **Copier ce dossier hors ligne, à deux endroits**, puis l'effacer de l'ordinateur. Ne jamais le committer.

GitHub ne montre plus jamais un secret, même au propriétaire : ces copies sont les seules.

Ce script fait tout, clé et envoi : aucune autre commande n'est nécessaire, et **on ne le lance qu'une fois**. Relancé, il refuse
de remplacer la clé. Les commandes de la partie suivante ne servent qu'en cas de problème.

## Changer la clé

### La clé a pu être vue ou volée, et je l'ai encore

```bash
scripts/release/rotate-signing.sh ~/florilege-key ~/florilege-key-2
```

Puis lancer le workflow Release. L'ancienne clé signe un certificat qui désigne la nouvelle : les téléphones reçoivent une
mise à jour ordinaire, sans rien perdre, même ceux qui ont sauté des versions. Ensuite :

- un téléphone à jour **refuse** tout ce que l'ancienne clé signe ;
- un téléphone pas encore à jour lui fait toujours confiance : faire ouvrir l'application partout, vite ;
- si c'est le compte GitHub qui a été piraté, changer d'abord son mot de passe et fermer les autres sessions ;
- garder le **nouveau dossier en entier** (`lineage.bin` compris) : il sert au changement suivant.

On peut recommencer autant de fois que nécessaire, toujours depuis le dernier dossier.

### GitHub a perdu les secrets, ou le dépôt a été recréé

Recréer d'abord l'environnement `release`. La même commande y déplace une clé confiée auparavant au dépôt entier.

```bash
scripts/release/send-signing.sh ~/florilege-key
```

### La clé ou son mot de passe est perdu, sans copie

Android n'a aucun recours : personne ne peut prouver que la nouvelle clé remplace l'ancienne. Si GitHub a encore les secrets,
les releases marchent toujours, mais il devient impossible de changer de clé.

```bash
scripts/release/setup-signing.sh --lost ~/florilege-key-neuve
```

Lancer ensuite Release en cochant « The key was lost ». Sur chaque téléphone : désinstaller, puis installer cette version. On
se reconnecte ; l'étiquette « Florilège » évite de retrier ce qui a été gardé, si la corbeille était active. L'historique des
réponses et les trophées sont perdus.

### Ce qui protège d'une erreur

| Erreur | Protection |
|---|---|
| Mauvais dossier donné au script | Comparé à la dernière release : refusé avant tout envoi |
| Secrets envoyés à moitié | Le workflow compare aussi, avant de publier |
| Écraser une clé | Les scripts exigent un dossier neuf |
| GitHub ne répond pas | Refusé : ce n'est pas la même chose que « aucune release » |

`scripts/release/test-signing.sh APK` essaie tout cela avec des clés jetables, sans rien envoyer.

## Un dépôt public, est-ce sûr ?

Oui. Les scripts ne contiennent aucun secret, et les lire n'aide pas à signer. Les secrets sont chiffrés chez GitHub, masqués dans
les journaux et jamais donnés à la pull request d'un fork. `lineage.bin` n'est pas secret : il est dans chaque APK.

- Le job qui compile n'a **aucun secret** : une dépendance piégée ne peut pas lire la clé. Un autre job, sans Gradle, signe.
- Les tests tournent sur une autre machine que la compilation, et aucune des deux ne reprend de cache : rien de ce qu'un test ou
  une exécution précédente a laissé n'est signé.
- Avant de signer, l'APK doit être celui de ce job (SHA-256), avec le bon identifiant, la version attendue et fermé au débogage
  (`check-unsigned.sh`).
- Les actions GitHub sont fixées par empreinte.
- Les secrets sont dans l'environnement `release`, réservé à `main`.

Reste le compte GitHub lui-même. À régler une fois :

- double authentification, de préférence une clé d'accès (passkey) ;
- Settings > Actions > General : approbation obligatoire pour les workflows de tous les contributeurs extérieurs ;
- ne donner le droit d'écriture à personne sans raison : qui peut écrire dans le dépôt peut lancer un workflow qui lit la clé.

## Mise à jour automatique

À l'ouverture, l'application lit la dernière release sur GitHub. S'il y en a une plus récente, l'accueil affiche
« Mettre à jour ». Un toucher télécharge, vérifie et installe. Android demande une autorisation la première fois.

Pour ne pas attendre : Options > « Chercher une nouvelle version ». La version installée est écrite tout en bas des options. Sinon, la
recherche se refait seule à l'ouverture, et au retour dans l'application après 12 heures.

Le dépôt s'appelait `immich-tri` : les versions 0.2.0 et 0.2.1 cherchent encore à cette adresse, et GitHub les redirige. **Ne jamais
recréer un dépôt de ce nom** : la redirection s'arrêterait, et ces versions ne verraient plus les mises à jour.

Rien n'est installé si un seul contrôle échoue :

| Contrôle | Où |
|---|---|
| Adresse en HTTPS chez GitHub, à chaque redirection | `Releases` |
| SHA-256 identique à celui que GitHub publie | `Releases` |
| Même application, version plus récente, celle annoncée | `ApkInstaller` |
| **Signature de l'application installée, ou d'une clé qu'elle a désignée** | `ApkInstaller`, puis Android |

Seule la signature protège d'un compte GitHub piraté : sa clé ne doit servir qu'au workflow.

La version `dev` ne se met pas à jour seule : sa clé est publique, une signature identique n'y prouverait rien. Pour
tester le mécanisme avec son propre serveur : `./gradlew assembleDev -PupdateUrl=http://127.0.0.1:2290/latest`.

## Tester soi-même la mise à jour

Fait sur un vrai téléphone, de la 0.2.0 à la 0.2.1. À refaire si `Releases` ou `ApkInstaller` change, de bout en bout :

1. Installer la dernière version depuis la page des releases. Elle se met à côté de la version `dev` ; les
   photos déjà triées avec la corbeille active ne sont pas reproposées, grâce à l'étiquette.
2. Lancer le workflow Release (`patch`).
3. Dans l'application : Options > « Application » > « Chercher une nouvelle version », puis « Mettre à jour ». Android demande une fois
   d'autoriser l'application à en installer.
4. Rouvrir : Options affiche la nouvelle version, et le compte et les réponses sont toujours là.

À vérifier aussi : en mode avion, la recherche dit qu'elle n'a pas de réponse et le reste marche. Un APK signé par une autre
clé est refusé : c'est testé par `ApkInstaller` et essayé sur émulateur.
