# Publier une version

Les versions sortent uniquement par le workflow **Release** (Actions > Release > Run workflow, puis patch, minor ou
major). Il incrémente `version.properties`, range la partie `## [Unreleased]` de `CHANGELOG.md` sous la nouvelle
version, teste, compile et signe l'APK, pousse l'étiquette `vX.Y.Z` et publie `tri-photos-X.Y.Z.apk`.

## À faire une seule fois

1. **Rendre les releases lisibles sans compte.** L'application n'a pas d'accès GitHub, et ne doit pas en contenir :
   tant que le dépôt est privé, elle ne trouve aucune mise à jour.
2. **Fusionner le travail dans `main`** : GitHub ne montre le workflow Release que s'il est sur cette branche.
3. **Créer la clé de signature** et la confier à GitHub, sur son propre ordinateur (il faut `keytool`, `openssl` et `gh`) :

   ```bash
   scripts/release/setup-signing.sh ~/tri-photos-key
   ```

   **Sauvegarder ce dossier hors ligne** : sans lui, plus aucune mise à jour possible, il faudrait désinstaller
   l'application. Ne jamais le committer.

### Sans le script

```bash
keytool -genkeypair -v -keystore tri-photos-release.jks -alias triphotos \
  -keyalg RSA -keysize 4096 -validity 36500
base64 -w0 tri-photos-release.jks > tri-photos-release.jks.b64
```

Ajouter ensuite les secrets dans GitHub (Settings > Secrets and variables > Actions) :

| Secret | Valeur |
|---|---|
| `SIGNING_KEYSTORE_BASE64` | contenu de `tri-photos-release.jks.b64` |
| `SIGNING_STORE_PASSWORD` | mot de passe du fichier |
| `SIGNING_KEY_ALIAS` | `triphotos` |
| `SIGNING_KEY_PASSWORD` | mot de passe de la clé |

Puis supprimer le fichier `.b64`, et sauvegarder la clé et ses mots de passe hors ligne.

## Mise à jour automatique

À l'ouverture, l'application lit la dernière release sur GitHub. S'il y en a une plus récente, l'accueil affiche
« Mettre à jour ». Un toucher télécharge, vérifie et installe. Android demande une autorisation la première fois.

Rien n'est installé si un seul contrôle échoue :

| Contrôle | Où |
|---|---|
| Adresse en HTTPS chez GitHub, à chaque redirection | `Releases` |
| SHA-256 identique à celui que GitHub publie | `Releases` |
| Même application, version plus récente, celle annoncée | `ApkInstaller` |
| **Signature identique à celle de l'application installée** | `ApkInstaller`, puis Android |

Seule la signature protège d'un compte GitHub piraté : sa clé ne doit servir qu'au workflow.

La version `dev` ne se met pas à jour seule : sa clé est publique, une signature identique n'y prouverait rien. Pour
tester le mécanisme avec son propre serveur : `./gradlew assembleDev -PupdateUrl=http://127.0.0.1:2290/latest`.

## Tester soi-même la mise à jour, avant de donner l'application

Le vrai chemin, de bout en bout, sur son propre téléphone :

1. Lancer le workflow Release (`minor`) : il publie la 0.2.0. L'installer depuis la page des releases. Elle s'installe à
   côté de la version `dev` ; les photos déjà triées avec la corbeille active ne sont pas reproposées, grâce à l'étiquette.
2. Lancer Release une seconde fois (`patch`) : 0.2.1.
3. Dans l'application 0.2.0 : Options > « Chercher une nouvelle version », puis « Mettre à jour ». Android demande une fois
   d'autoriser l'application à en installer.
4. Rouvrir : Options affiche « Version 0.2.1 », et le compte et les réponses sont toujours là.

À vérifier aussi : en mode avion, la recherche dit qu'elle n'a pas de réponse et le reste marche. Un APK signé par une autre
clé est refusé : c'est testé par `ApkInstaller` et essayé sur émulateur.
