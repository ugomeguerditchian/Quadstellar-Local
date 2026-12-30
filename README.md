<p align="center">
  <img src="media/banner.svg" width="100%" alt="Quadstellar Local pour Android et Windows">
</p>

<p align="center">
  <strong>Pilote le Quadstellar d’origine avec ses quatre volets motorisés.</strong><br>
  Choisis une scène sur ton téléphone, éteins l’écran et laisse Windows animer les six zones RVB.
</p>

<p align="center">
  <a href="https://github.com/ugomeguerditchian/Quadstellar-Local/releases/download/v0.4.0/Quadstellar-Local-0.4.0.apk"><strong>Télécharger pour Android</strong></a>
  &nbsp; · &nbsp;
  <a href="https://github.com/ugomeguerditchian/Quadstellar-Local/releases/download/v0.4.0/Quadstellar-Windows-0.4.0.exe"><strong>Télécharger pour Windows x64</strong></a>
  &nbsp; · &nbsp;
  <a href="https://github.com/ugomeguerditchian/Quadstellar-Local/releases/latest">Dernière version et empreintes</a>
</p>

## Le Studio en mouvement

<img src="media/studio.gif" width="100%" alt="Aperçu animé de trois scènes. Prisme fait tourner les couleurs, Duel croise deux comètes, Perséides allume des étoiles filantes.">

Douze scènes se partagent les quatre branches et les deux zones du logo. Règle la vitesse et la luminosité, choisis une teinte pour **Comète**, **Supernova** ou **Réacteur**, puis enregistre ton profil sur Android. Pour garder une image de l’animation, mets l’aperçu en pause et touche **Figer ces couleurs**.

| Ambiance | Scènes |
| --- | --- |
| Ciel et lumière | Boréale · Solstice · Nébuleuse · Perséides |
| Énergie | Magma · Duel · Supernova · Réacteur |
| Couleurs en mouvement | Comète · Synthwave · Marée · Prisme |

L’aperçu est une simulation. Le direct envoie jusqu’à quatre images par seconde. La fluidité et la restitution des couleurs dépendent du contrôleur.

## Deux écrans, un boîtier

<p align="center">
  <img src="media/windows.png" width="74%" alt="Le Studio sous Windows, les douze effets, le réglage de la luminosité et de la vitesse">
  &nbsp;
  <img src="media/android.png" width="23%" alt="Aperçu 3D de trois quarts et sélection de Prisme sur Android">
</p>

**Android 8 et versions suivantes**. Fais pivoter le boîtier en 3D, touche une zone pour changer sa couleur ou choisis un effet intégré. Le téléphone pilote aussi les ventilateurs et les volets, et affiche la température. Tu peux explorer les scènes hors connexion.

**Windows x64**. Lance un effet depuis le PC ou utilise Android comme télécommande. Le relais continue après fermeture de la fenêtre. Un double-clic sur son icône près de l’horloge rouvre le Studio. Le dernier effet Studio actif reprend à l’ouverture de session si le réseau et le contrôleur répondent.

## Connexion

<img src="media/link.svg" width="100%" alt="Android choisit l’effet. Le PC Windows fait tourner l’animation et transmet les couleurs au Quadstellar.">

**Tu utilises déjà Quadstellar Local ?** Installe l’APK sur la version précédente sans la désinstaller. Garde les données de l’application et la configuration Wi-Fi du boîtier. Le relais réutilise cette association avec ton accord. Aucune réinitialisation n’est prévue.

1. **Sur Android**, connecte-toi au Wi-Fi de la maison. Vérifie que le boîtier répond dans l’application. Pour une première installation, consulte le [guide Android](Android/README.md#premier-essai).
2. **Sur Windows**, garde le fichier EXE dans un dossier permanent et ouvre-le. Clique sur **Associer mon téléphone**, choisis l’interface de la maison, puis **Afficher le code du PC**. Le PC peut être relié à la box par Ethernet. Le boîtier conserve sa connexion Wi-Fi.
3. **Sur le téléphone**, ouvre **PC → Relier mon PC**. Recopie l’adresse IPv4 et les cinq groupes de quatre caractères, puis touche **Demander l’association**. Vérifie les six chiffres sur les deux écrans avant de confirmer sur le PC.
4. **Dans Éclairage → Studio**, choisis par exemple **Prisme** et touche **Appliquer via le PC**. Une fois la commande acceptée, tu peux éteindre le téléphone. Garde le PC éveillé et la session ouverte.
5. Pour retrouver le relais au prochain démarrage, coche **Réglages → Lancer à l’ouverture de ma session Windows**. **Quitter complètement** arrête le programme pour cette session.

### Quel appareil doit rester allumé ?

| Mode | Pendant la lecture |
| --- | --- |
| Effet intégré ou couleurs fixes | Le contrôleur du boîtier s’en charge après application. |
| Studio en direct depuis Android | L’onglet Éclairage reste au premier plan sur le téléphone. |
| Studio via le PC | Le relais Windows reste actif. Le téléphone peut s’éteindre. |

Si tu sélectionnes un effet intégré via le PC, le relais arrête l’animation en cours et envoie le nouveau réglage. Le mode **Carte mère** suppose un câble de synchronisation adapté. La couleur dépend alors de la carte mère.

<details>
<summary><strong>Le PC ne voit pas le boîtier</strong></summary>

- Vérifie que le téléphone, le PC et le contrôleur sont sur le même sous-réseau IPv4 privé, sans VPN ni isolation des clients Wi-Fi. Le RJ45 du PC passe par le réseau de la maison.
- Vérifie l’interface choisie dans Windows. Si le pare-feu demande une autorisation, limite-la au réseau domestique de confiance. Ne redirige aucun port depuis Internet.
- Si l’adresse a changé, vérifie celle du PC dans le menu **PC** et actualise la connexion au boîtier depuis Android. L’application Windows vérifie la réponse du boîtier avant de sauvegarder l’association.
- Si le boîtier ne répond toujours pas au PC, conserve l’association Android. La compatibilité de chaque micrologiciel avec une deuxième adresse source reste à confirmer.

</details>

## Mises à jour

La version **0.4.0** vérifie automatiquement les [publications GitHub](https://github.com/ugomeguerditchian/Quadstellar-Local/releases) au plus une fois par jour lorsque l’application fonctionne. Tu peux désactiver la vérification ou la lancer manuellement depuis **PC** sur Android et **Réglages** sous Windows. L’installation demande toujours ton intervention.

- **Android** propose l’APK de la nouvelle version. Installe-le sur la version existante pour conserver les profils. Les APK publiés emploient la même clé de test que la version 0.3.0.
- **Windows** ouvre la publication correspondante. Quitte complètement le relais et remplace l’EXE en gardant son nom et son chemin pour conserver le démarrage automatique. L’EXE est autonome et sans signature d’éditeur. Les empreintes SHA-256 sont jointes à la publication.

Ces mises à jour concernent les applications. Le [micrologiciel du boîtier](Android/docs/firmware.md) reste inchangé.

## Réseau et confidentialité

La commande fonctionne sur le réseau local sans compte. Le relais écoute sur l’interface choisie pendant l’invitation puis après association (TCP 45876). La liaison téléphone–PC utilise TLS avec vérification du certificat. Windows conserve l’association sous la protection du compte utilisateur. Le téléphone partage son identifiant d’installation et les adresses du contrôleur avec le PC autorisé. Le mot de passe Wi-Fi reste hors de cet échange.

Le protocole UDP du boîtier et la [configuration Wi-Fi initiale](Android/docs/pair.md) par ESPTouch v1 ne chiffrent pas les commandes ou les identifiants au niveau applicatif. Utilise un réseau de confiance. La vérification de version contacte GitHub sans transmettre les réglages, adresses du boîtier ou profils.

## Construire et vérifier

Avec PowerShell 7 sur Windows, le SDK .NET 10, un JDK 21, Android SDK 35 et les Build Tools 35.0.0, exécute depuis la racine du dépôt les commandes utiles.

```powershell
# Android avec les tests JVM, puis signature locale de développement
./Android/build.ps1

# Transport Windows simulé en mémoire
dotnet run --project Tests/ControllerTests.csproj -c Release

# Relais Windows x64 autonome
dotnet publish Relay/Quadstellar.csproj -c Release -r win-x64 --self-contained true
```

La clé de développement générée lors d’une compilation locale est propre à cette compilation et aux suivantes qui la réutilisent. Elle ne permet pas de mettre à jour l’APK publié. [Instructions Android](Android/README.md#reconstruction-sous-windows) · [Commandes](Android/docs/protocol.md) · [Transport Wi-Fi](Android/docs/transport.md)

L’installation Android, le moteur d’effets et le passage de relais ont été vérifiés en émulation et avec un contrôleur simulé. **La connexion Windows au boîtier physique reste expérimentale.** Commence par un essai court et vérifie le résultat sur les LED.

---

Projet indépendant pour le Quadstellar original. Aucune affiliation avec DeepCool ou Gamer Storm. Le dépôt ne contient pas l’ancienne application. Les sources adaptées d’ESPTouch sont soumises à la [licence d’Espressif](Android/app/src/main/assets/ESPTouch-LICENSE.txt).
