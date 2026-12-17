# Publier une bêta iOS sur TestFlight

Le workflow [iOS TestFlight](../.github/workflows/ios-testflight.yml) archive le schéma `iosApp` pour `dev.orestegabo.sequo.Sequo`, avec l’équipe Apple `V2BJSBRM66`.

## Préparer l’accès Apple

1. Dans **App Store Connect → Apps**, vérifier que la fiche iOS de Sequo correspond à cet identifiant et que les coordonnées et le compte de démonstration pour la revue bêta sont à jour. [Créer la fiche d’app](https://developer.apple.com/help/app-store-connect/create-an-app-record/add-a-new-app/)
2. Exporter le certificat **Apple Distribution** et sa clé privée en `.p12` protégé par mot de passe. Télécharger un profil iOS **App Store Connect** créé manuellement et correspondant au même certificat, à la même équipe et au même bundle ID. [Créer le profil de distribution](https://developer.apple.com/help/account/provisioning-profiles/create-an-app-store-provisioning-profile/)
3. Dans **Users and Access → Integrations**, utiliser une clé API d’équipe App Store Connect avec le rôle **App Manager** pour le transfert et la soumission à la revue bêta. Conserver le fichier `.p8`, son **Key ID** et l’**Issuer ID** de la même équipe. [Clés API d’équipe](https://developer.apple.com/help/app-store-connect/get-started/app-store-connect-api/) · [Testeurs externes](https://developer.apple.com/help/app-store-connect/test-a-beta-version/invite-external-testers/)

## Configurer l’environnement GitHub

Dans **Settings → Environments → testflight**, limiter les déploiements aux branches `main` et `beta`. Ajouter les six secrets à cet environnement. [Gestion des secrets GitHub Actions](https://docs.github.com/en/actions/how-tos/write-workflows/choose-what-workflows-do/use-secrets)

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

Depuis le dépôt, GitHub CLI peut recevoir les données directement sur l’entrée standard. Les trois autres secrets peuvent être saisis dans l’invite de `gh secret set --env testflight NOM_DU_SECRET`. [Documentation de `gh secret set`](https://cli.github.com/manual/gh_secret_set)

```sh
base64 -i "/chemin/Distribution.p12" | gh secret set --env testflight IOS_DISTRIBUTION_P12_BASE64
base64 -i "/chemin/Sequo_AppStore.mobileprovision" | gh secret set --env testflight IOS_PROVISIONING_PROFILE_BASE64
base64 -i "/chemin/AuthKey.p8" | gh secret set --env testflight ASC_API_KEY_P8_BASE64
```

Le Base64 reste aussi sensible que les fichiers d’origine. Conserver ces valeurs dans les secrets GitHub. Le workflow les décode dans des fichiers temporaires privés, utilise un trousseau dédié à l’exécution et installe le profil le temps de signer. Il retire le trousseau, le profil et les fichiers temporaires à la fin du job. [Signature iOS sur un runner macOS](https://docs.github.com/en/actions/how-tos/deploy/deploy-to-third-party-platforms/sign-xcode-applications)

Avant l’expiration du certificat ou du profil, renouveler les éléments de signature correspondants dans l’environnement GitHub. Le profil doit contenir le certificat utilisé par le fichier `.p12`.

Définir `TESTFLIGHT_EXTERNAL_GROUP_IDS` dans les variables de l’environnement `testflight`. Y renseigner les identifiants des groupes externes de Sequo à diffuser, séparés par des espaces. Inscrire les nouveaux testeurs dans un groupe configuré. `TESTFLIGHT_WHAT_TO_TEST` permet de personnaliser les consignes en français pour une nouvelle version.

## Lancer et retrouver la bêta

- Un push sur `beta` déclenche une publication. Pour lancer celle-ci manuellement, ouvrir **Actions → iOS TestFlight → Run workflow**, choisir `main` ou `beta` et laisser les deux champs vides. [Déclenchement manuel](https://docs.github.com/en/actions/how-tos/manage-workflow-runs/manually-run-a-workflow)
- `MARKETING_VERSION` définit la version dans Xcode. La prochaine version est **1.0.14**. Le numéro de build est distinct et le workflow vérifie sa disponibilité avant le transfert.
- Le groupe interne reçoit automatiquement les builds Xcode éligibles. Pour les groupes externes configurés, le workflow attend le traitement du build, active les notifications et le soumet à la revue bêta si Apple l’exige. Apple informe les testeurs lorsque le build est disponible. [Inviter des testeurs externes](https://developer.apple.com/help/app-store-connect/test-a-beta-version/invite-external-testers/)
- La déclaration d’exportation actuelle est indiquée dans `iosApp/iosApp/Info.plist`. Vérifier `ITSAppUsesNonExemptEncryption` si les bibliothèques ou la mise en œuvre du chiffrement changent. [Documentation Apple sur le chiffrement](https://developer.apple.com/documentation/bundleresources/information-property-list/itsappusesnonexemptencryption)
- Si Apple demande des informations de conformité ou si le traitement dépasse la durée du job, vérifier le build dans App Store Connect. Une fois le blocage résolu, relancer le workflow avec **existing_version** et **existing_build**. Ce mode reprend la distribution du même build. Il permet aussi de diffuser un build transféré depuis Xcode Organizer. [Statuts des builds](https://developer.apple.com/help/app-store-connect/reference/app-uploads/app-build-statuses/)
