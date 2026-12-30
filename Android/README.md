# Quadstellar Local 0.4.0

Application Android indépendante pour le Quadstellar d’origine avec volets motorisés. Elle vise une connexion locale au contrôleur Wi-Fi et conserve les profils sur le téléphone. Elle ne contient ni compte en ligne, ni mise à jour du micrologiciel, ni fonction de réinitialisation. Les effets du Studio et le débit des commandes restent à tester sur le boîtier physique.

## Aperçu 3D

Cette version s’installe par-dessus les versions 0.1.0, 0.2.0 et 0.3.0 signées avec la même clé de test. Pour conserver l’association et les profils, installer la mise à jour sans effacer les données.

Dans **Éclairage**, glisser sur le modèle pour le faire pivoter. Le sélecteur d’angle propose les vues de trois quarts gauche et droite, la face et le dos. Toucher l’icône d’agrandissement pour passer au plein écran. Pour essayer les animations, choisir **Mes profils** puis **Aurore**. Le bouton de pause agit uniquement sur l’aperçu.

En mode **Par zone**, toucher une des bandes de la façade ou utiliser le menu **Zone**. Le bouton multicolore ouvre les curseurs RVB sous la palette. La luminosité, la couleur et la vitesse des effets mettent à jour l’image pendant le réglage. Ces gestes fonctionnent sans Wi-Fi et ne commandent pas le boîtier.

Le modèle est une approximation géométrique interactive inspirée de la [notice du Quadstellar](https://www.deepcool.com/download/pdf/Quadstellar.pdf) et d’une [vue de trois quarts](https://www.terabyteshop.com.br/produto/11157/gabinete-gamer-deepcool-quadstellar-rgb-full-tower-vidro-temperado-black-s-fonte-dp-eatx-quadstlr). Les textures, les reflets et les effets sont calculés localement. Les composants internes et la face arrière sont simplifiés. Le minutage des effets est indicatif. Le mode carte mère ne fournit aucune couleur à prévisualiser. Si OpenGL ES ne démarre pas, l’application revient à une vue de face simplifiée.

Dans la V1.3, le masque local_control.png superpose deux régions au centre de la façade. Le nouveau dessin interprète les zones 5 et 6 comme le contour et le motif central du logo. Le repérage sur le boîtier physique reste à confirmer. Les identifiants des zones et la transmission sont inchangés.

## Relais Windows en version 0.4.0

Pour garder un effet après extinction de l’écran du téléphone, ouvrir **PC → Relier mon PC**. Le [guide de connexion](../README.md#connexion) décrit les étapes côté Windows. Le bouton **Appliquer via le PC** transfère le réglage de l’éclairage. Le PC prend en charge l’animation et peut la reprendre à l’ouverture de session. L’application Android reste nécessaire pour la ventilation, les volets et le suivi.

Le menu **PC** permet également de vérifier les mises à jour sur GitHub et de désactiver la vérification quotidienne. L’installation reste manuelle.

## Éclairage et profils

**Flux multicolore** se trouve sous **Éclairage → Ensemble → Effet**. Pour comparer au boîtier, choisir la vue **Face** et régler la vitesse à 50 %. L’aperçu reprend une boucle estimée de 3,07 s, avec quatre branches unies, une brève baisse d’intensité sur la bande du bas et des changements décalés entre le losange et le logo. Les couleurs et les temps des autres vitesses sont des estimations. Le téléphone ne reçoit pas la phase de l’animation réelle. Le mode 22 envoyé au boîtier reste inchangé.

**Mes profils** contient quatre nouvelles palettes animées. Éclipse, Lagon, Crépuscule et Glacier combinent des couleurs par zone avec les animations intégrées au boîtier. Après application, le contrôleur peut jouer ces modes seul. La persistance après une coupure d’alimentation n’est pas garantie.

**Éclairage → Studio** propose douze effets générés sur le téléphone ou le PC. Aucun accès réseau n’est nécessaire pour les prévisualiser. Ils peuvent être enregistrés dans Mes profils.

| Effet | Mouvement |
|---|---|
| Boréale | Vagues de menthe, bleu et violet |
| Magma | Braises et pulsations orangées |
| Comète | Passage lumineux de branche en branche, avec traînée dans la couleur choisie |
| Synthwave | Croisements de rose, bleu et violet |
| Marée | Vague du bas vers le haut, du bleu nuit à l’écume |
| Supernova | Onde du logo vers la périphérie, dans la couleur choisie |
| Prisme | Rotation de l’arc-en-ciel autour de la façade |
| Solstice | Aube et crépuscule, du prune à l’or |
| Duel | Comètes de glace et de feu qui se croisent en un éclat blanc |
| Nébuleuse | Tourbillon de nuages indigo et roses autour du cœur |
| Réacteur | Impulsions des branches au cœur, dans la couleur choisie |
| Perséides | Étoiles filantes dorées et bleues |

Pour copier une image dans **Par zone**, faire défiler le panneau et toucher **Figer ces couleurs**. La pause de l’aperçu aide à choisir le moment. La copie prépare un éclairage fixe que l’on peut retoucher et enregistrer avant l’envoi.

## Mode direct sans PC

**Démarrer le direct** nécessite une connexion et six zones. Après confirmation, l’application envoie au plus quatre réglages de six couleurs par seconde. Le débit réel accepté par le contrôleur et la façon dont il mémorise les commandes sont inconnus. Commencer par un essai court et vérifier les transitions sur le boîtier. Les commandes UDP ne garantissent pas la réception. La simulation 3D hors ligne est plus fluide que le direct.

Le direct s’arrête avec le bouton prévu, en quittant l’onglet Éclairage, à la mise en arrière-plan, en cas de perte du Wi-Fi ou si le boîtier ne répond plus au relevé périodique. Il ne redémarre jamais seul. La pause de la vue 3D agit uniquement sur l’aperçu. Après l’arrêt, le boîtier devrait rester sur les dernières couleurs reçues. Pour revenir à un effet autonome, appliquer un autre profil.

## Premier essai

1. Installer **Quadstellar-Local-0.4.0.apk** sur un téléphone Android 8 ou plus récent. La signature de test et le paquet `fr.quadstellar.local` sont distincts de l’ancienne appli `app.gamer.quadstellar`. Garder celle-ci installée.
2. Hors connexion, utiliser **Mes profils** pour enregistrer une couleur, un effet et une luminosité. L’image de la façade représente les réglages choisis. Les mesures sont absentes jusqu’à la réponse du boîtier.
3. À proximité du PC alimenté, connecter le téléphone au même réseau local que le boîtier. Choisir **Connecter mon boîtier**, puis **Rechercher le boîtier**. Cette recherche peut associer le contrôleur disponible à la nouvelle application. La V1.3 décrit une seule association par contrôleur. Si l’ancienne appli fonctionne toujours, éviter de réinitialiser la carte pour cet essai.
4. Si la température et les tours par minute s’affichent, utiliser **Éclairage**, **Ensemble**, **Fixe**. Choisir une couleur distincte et toucher **Appliquer l’éclairage**. Vérifier visuellement. Le message d’envoi ne prouve pas l’exécution de la commande.
5. Pour les ventilateurs, commencer par **Normal** sur un seul groupe. Pour tester les volets, dégager la façade. Les deux opérations demandent une confirmation. La position des volets est celle de la découverte, sans retour de position en continu.
6. Si la connexion échoue, vérifier l’alimentation du contrôleur, le réseau local, l’isolation des clients et l’association existante. Pour un retour de test, noter le modèle de téléphone, la version Android, l’étape exacte, le message affiché et la réaction des LED. Ne jamais communiquer de mot de passe.

## Configuration initiale

**Configurer le Wi-Fi** est destiné à un contrôleur compatible ESP8266 ou ESP32 déjà en attente d’association. Le téléphone doit être sur un Wi-Fi 2,4 GHz. Android peut demander la localisation précise pour accéder aux informations du Wi-Fi. Le programme ne collecte pas de coordonnées GPS.

**ESPTouch v1 diffuse les informations Wi-Fi sans chiffrement applicatif.** Des appareils proches pourraient les lire. N’utiliser cette procédure que dans un environnement de confiance, de préférence avec un réseau dédié. Aucun mot de passe n’est enregistré dans les préférences ou les journaux de l’application. La recherche d’un boîtier déjà connecté ne demande aucun mot de passe. Voir le [guide d’appairage](docs/pair.md) et la [documentation d’Espressif](https://docs.espressif.com/projects/esp-idf/en/stable/esp32/api-reference/network/esp_smartconfig.html).

## Fonctions

- Aperçu 3D des couleurs. Réglage global ou en six zones, haut, droite, bas, gauche, contour du logo et centre du logo. Douze effets en mode global et commande de synchronisation avec la carte mère si le câblage est adapté. Neuf effets par zone.
- Création, remplacement et suppression de profils lumineux. Huit préréglages inclus. Charger un profil modifie uniquement l’aperçu.
- Admission et extraction indépendantes. Profils Performance, Normal, Silencieux et vitesse fixe de 30 à 100 %. Cette borne est un choix de l’interface et ne garantit pas un refroidissement suffisant.
- Commande d’ouverture ou de fermeture des quatre volets motorisés.
- Courbe des 360 dernières températures du boîtier avec minimum et maximum. Actualisation toutes les dix secondes environ au premier plan. Alerte visuelle réglable et désactivée par défaut. Aucune action automatique sur le refroidissement. Quitter la session efface la courbe.

## Vérifications et limites

L’APK de test a été installée puis démarrée dans un émulateur Android 17. Les essais ont vérifié le rendu sur plusieurs tailles d’écran, les profils après redémarrage, l’absence de Wi-Fi et le parcours de configuration sans saisie d’identifiants. Une copie de test distincte, reliée à un contrôleur simulé en mémoire, a servi à vérifier la chaîne de commande, l’alerte, la courbe et l’absence de réponse. Aucun simulateur n’est intégré à l’APK distribuée.

Les tests JVM couvrent 36 vérifications des commandes, 169 du transport, 99 de la persistance des profils et 703 de la prévisualisation. Deux autres séries vérifient les douze animations du Studio, leurs cycles, les intervalles d’envoi, le mode fixe et les couleurs des trames. Un dernier test contrôle les 2 390 triangles du modèle, 480 cadrages et 72 sélections de zones. Le SDK Espressif, l’appairage radio et les réponses réelles du boîtier restent à valider sur matériel. Le programme est à utiliser sur un réseau de confiance. Voir les [commandes](docs/protocol.md), le [transport](docs/transport.md) et la [fiche Gamer Storm](https://www.gamerstorm.com/jp/product/CASES/2018-07/2238_8876.shtml).

## Version du contrôleur

Quand le boîtier a répondu, toucher **Connecté** en haut à droite et relever la ligne **Micrologiciel**. Il suffit de noter les trois nombres. Les adresses du réseau ne sont pas nécessaires. Le [point sur le firmware](docs/firmware.md) explique ce que permet de vérifier l’ancienne application et contient une demande prête à copier pour DeepCool.

## PC connecté à la box par Ethernet

Le protocole de commande est local et utilise UDP. Un client Windows devrait pouvoir joindre un contrôleur déjà connecté au Wi-Fi 2,4 GHz depuis le même réseau Ethernet, si la box autorise la communication entre ces appareils et si le contrôleur accepte l’association. Le RJ45 de la carte mère ne relie pas directement le PC à la carte Wi-Fi du boîtier. L’APK Android utilise le Wi-Fi. Le [relais Windows](../Relay) réutilise l’identifiant de cette installation, après confirmation.

## Reconstruction sous Windows

Avec PowerShell 7, le JDK 21, Android SDK Platform 35 et Build Tools 35.0.0 installés, exécuter dans le dossier décompressé

```powershell
./build.ps1 -Sdk "$env:LOCALAPPDATA\Android\Sdk" -Java "C:\Program Files\Java\jdk-21.0.12"
```

Adapter le chemin du JDK au besoin. Le script autonome compile les ressources et le Java, lance les tests, produit le DEX puis aligne et signe l’APK. Il n’effectue aucun téléchargement. Le résultat est dans `out/`. Les fichiers Gradle sont aussi fournis pour l’import du projet dans Android Studio. La construction validée ici est celle du script PowerShell.

Le script génère une clé de test locale au premier lancement. Conserver cette clé pour les mises à jour et ne jamais la partager. La clé privée utilisée pour le binaire fourni est conservée séparément dans l’espace de travail. Une compilation signée par une autre clé ne peut pas mettre à jour ce binaire en place. Désinstaller l’application ou effacer ses données fait perdre l’identifiant d’association et les profils.

## Dépendance

La bibliothèque [ESPTouch Android v1.1.2](https://github.com/EspressifApp/EsptouchForAndroid/tree/370face1de6f22bfd9fc70abfc9e31d13c228d56/esptouch) est incorporée sous forme de sources adaptées. La [licence Espressif](app/src/main/assets/ESPTouch-LICENSE.txt) limite l’usage aux modules ESP8266 ou ESP32. Aucun fichier Java décompilé de l’APK de 2019 n’est utilisé pour la compilation de Quadstellar Local.
