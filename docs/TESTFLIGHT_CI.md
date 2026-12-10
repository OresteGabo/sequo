# Publier une bêta iOS sur TestFlight

Le workflow [iOS TestFlight](../.github/workflows/ios-testflight.yml) archive le schéma `iosApp` pour `dev.orestegabo.sequo.Sequo`, avec l’équipe Apple `V2BJSBRM66`.

## Préparer l’accès Apple

1. Dans **App Store Connect → Apps**, vérifier qu’une fiche iOS existe pour cet identifiant dans le compte de l’équipe SEQUO. Le dernier essai local s’est arrêté avant le transfert avec `No provider associated with App Store Connect user`. Vérifier l’accès au fournisseur de cette équipe avec le titulaire du compte. [Créer la fiche d’app](https://developer.apple.com/help/app-store-connect/create-an-app-record/add-a-new-app/)
2. Exporter le certificat **Apple Distribution** et sa clé privée en `.p12` protégé par mot de passe. Télécharger un profil iOS **App Store Connect** créé manuellement et correspondant au même certificat, à la même équipe et au même bundle ID. [Créer le profil de distribution](https://developer.apple.com/help/account/provisioning-profiles/create-an-app-store-provisioning-profile/)
3. Dans **Users and Access → Integrations**, utiliser une clé API d’équipe App Store Connect avec un rôle autorisé à transférer les builds. Conserver le fichier `.p8`, son **Key ID** et l’**Issuer ID** de la même équipe. [Clés API d’équipe](https://developer.apple.com/help/app-store-connect/get-started/app-store-connect-api/) · [Rôles autorisés](https://developer.apple.com/help/app-store-connect/manage-builds/upload-builds/)

## Configurer les secrets du dépôt GitHub

Dans le dépôt **Sequo**, ouvrir **Settings → Secrets and variables → Actions → New repository secret**. Ajouter les six entrées suivantes. [Gestion des secrets GitHub Actions](https://docs.github.com/en/actions/how-tos/write-workflows/choose-what-workflows-do/use-secrets)

| Secret | Valeur |
| --- | --- |
| `IOS_DISTRIBUTION_P12_BASE64` | Certificat et clé privée `.p12` encodés en Base64 |
| `IOS_DISTRIBUTION_P12_PASSWORD` | Mot de passe du fichier `.p12` |
| `IOS_PROVISIONING_PROFILE_BASE64` | Profil `.mobileprovision` encodé en Base64 |
| `ASC_API_KEY_P8_BASE64` | Fichier de clé API `.p8` encodé en Base64 |
| `ASC_KEY_ID` | Key ID de cette clé |
| `ASC_ISSUER_ID` | Issuer ID de l’équipe App Store Connect |

Sur macOS, exécuter une ligne à la fois et coller le résultat dans le secret correspondant.

```sh
base64 -i "/chemin/Distribution.p12" | pbcopy
base64 -i "/chemin/Sequo_AppStore.mobileprovision" | pbcopy
base64 -i "/chemin/AuthKey.p8" | pbcopy
```

Depuis le dépôt, GitHub CLI peut recevoir les données directement sur l’entrée standard. Les trois autres secrets peuvent être saisis dans l’invite de `gh secret set NOM_DU_SECRET`. [Documentation de `gh secret set`](https://cli.github.com/manual/gh_secret_set)

```sh
base64 -i "/chemin/Distribution.p12" | gh secret set IOS_DISTRIBUTION_P12_BASE64
base64 -i "/chemin/Sequo_AppStore.mobileprovision" | gh secret set IOS_PROVISIONING_PROFILE_BASE64
base64 -i "/chemin/AuthKey.p8" | gh secret set ASC_API_KEY_P8_BASE64
```

Le Base64 reste aussi sensible que les fichiers d’origine. Conserver ces valeurs dans les secrets GitHub. Le workflow les décode dans des fichiers temporaires privés, utilise un trousseau dédié à l’exécution et installe le profil le temps de signer. Il retire le trousseau, le profil et les fichiers temporaires à la fin du job. [Signature iOS sur un runner macOS](https://docs.github.com/en/actions/how-tos/deploy/deploy-to-third-party-platforms/sign-xcode-applications)

## Lancer et retrouver la bêta

- Un push sur `beta` déclenche le workflow. Pour un lancement manuel, ouvrir **Actions → iOS TestFlight → Run workflow**, puis choisir la branche. Le fichier du workflow doit aussi être présent sur la branche par défaut pour `workflow_dispatch`. [Déclenchement manuel](https://docs.github.com/en/actions/how-tos/manage-workflow-runs/manually-run-a-workflow)
- Le numéro de build tient compte du numéro de run, de sa tentative et des builds déjà visibles dans App Store Connect. Le workflow vérifie à nouveau le numéro juste avant le transfert. La version marketing définie dans Xcode est conservée.
- Après un transfert réussi, attendre le traitement Apple et ouvrir **App Store Connect → Sequo → TestFlight** pour retrouver la version et l’affecter aux testeurs. Le workflow transfère uniquement la bêta vers App Store Connect. La soumission publique sur l’App Store se fait séparément. [Traitement des builds](https://developer.apple.com/help/app-store-connect/manage-builds/upload-builds/)
