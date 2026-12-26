# Publier une version

Les versions sortent uniquement par le workflow **Release** (Actions > Release > Run workflow, puis patch, minor ou
major). Il incrémente `version.properties`, range la partie `## [Unreleased]` de `CHANGELOG.md` sous la nouvelle
version, teste, compile et signe l'APK, pousse l'étiquette `vX.Y.Z` et publie `tri-photos-X.Y.Z.apk`.

## À faire une seule fois

1. **Rendre les releases lisibles sans compte.** L'application n'a pas d'accès GitHub, et ne doit pas en contenir :
   tant que le dépôt est privé, elle ne trouve aucune mise à jour.
2. **Créer la clé de signature**, sur son propre ordinateur :

   ```bash
   keytool -genkeypair -v -keystore tri-photos-release.jks -alias triphotos \
     -keyalg RSA -keysize 4096 -validity 36500
   base64 -w0 tri-photos-release.jks > tri-photos-release.jks.b64
   ```

3. **Ajouter les secrets** dans GitHub (Settings > Secrets and variables > Actions) :

   | Secret | Valeur |
   |---|---|
   | `SIGNING_KEYSTORE_BASE64` | contenu de `tri-photos-release.jks.b64` |
   | `SIGNING_STORE_PASSWORD` | mot de passe du fichier |
   | `SIGNING_KEY_ALIAS` | `triphotos` |
   | `SIGNING_KEY_PASSWORD` | mot de passe de la clé |

4. Supprimer le fichier `.b64` et **sauvegarder la clé et ses mots de passe** hors ligne. Sans elle, plus aucune mise
   à jour possible : il faudrait désinstaller l'application, donc perdre les réponses. Ne jamais la committer.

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
