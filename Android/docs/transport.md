# Transport Wi-Fi du Quadstellar d'origine

Cette réécriture s’appuie sur la lecture de la V1.3 Android, version 26 de `app.gamer.quadstellar`. Les échanges ont été simulés en mémoire. La compatibilité avec la carte électronique reste à vérifier.

## Utilisation

Le contrôleur doit déjà être connecté au réseau local. Le téléphone doit pouvoir communiquer avec lui sans isolation entre appareils. Utiliser uniquement le réseau où se trouve son propre boîtier. Conserver l’ancienne installation et son association pour les essais.

Le programme crée un UUID aléatoire par installation et le conserve localement. Le contrôleur peut encore reconnaître uniquement l’ancienne application. La recherche d’origine emploie le message `wbind`, qui peut demander une association. Un bouton doit déclencher explicitement cet échange. La recherche ne configure pas les identifiants Wi-Fi et ne réinitialise pas le contrôleur. Si le boîtier ne répond pas, éviter de le réinitialiser tant que la procédure de remise en service n’a pas été vérifiée.

Les appels sont synchrones et doivent s’exécuter hors du fil principal Android. Le constructeur peut recevoir `network::bindSocket` pour sélectionner le Wi-Fi. Chaque opération ferme sa propre socket.

| Appel Java | Comportement |
|---|---|
| `discover()` | Une diffusion locale, trois secondes d’écoute et une réponse au maximum par adresse MAC. Une liste vide signifie qu’aucune réponse compatible n’est arrivée. |
| `refresh(device)` | Deux demandes individuelles, pour les ventilateurs puis la température, avec un délai de réponse d’une seconde chacune. |
| `send(device, command)` | Un seul envoi au boîtier choisi. Le succès de l’appel ne confirme pas l’exécution de la commande. |

Les indicateurs `freshFans` et `freshTemperature` distinguent les données actuelles des dernières valeurs connues si une seule mesure répond. L’absence des deux réponses déclenche une `SocketTimeoutException`. La température et les vitesses sont les seules mesures renouvelées par `refresh`. L’état des volets et l’alimentation de l’éclairage restent ceux de la découverte.

## Correspondances vérifiées dans la V1.3

Les positions sont numérotées à partir de zéro.

* `ui/fragment/HomeFragment.scan`, `Prefix.SCAN_WIFI_DEVICE` et `utils/ByteUtils.append` forment une requête de découverte de 50 octets. L’identifiant de 16 octets occupe les positions 6 à 21, suivi de quatre zéros et de la valeur 74. L’adresse de diffusion est 255.255.255.255, port UDP 5876. Aucune énumération d’adresses IP.
* `net/UdpClient.recvData` traite les réponses sur la socket d’émission. Le port 9432 distinct sert au signal de présence, qui n’est pas utilisé ici. La réponse de découverte de type 1 doit contenir l’identifiant de cette installation en position 7. Le boîtier est identifié par les six octets en position 27 et par l’IP source du datagramme.
* La réponse de découverte contient la température aux positions 39 et 40, les volets en 41, le nombre de groupes PWM en 42, les vitesses aux positions 46 et 51, l’éclairage en 53 et le nombre de zones en 55. La vitesse est donnée en tours par minute sur deux octets de poids fort en premier. La température est donnée en degrés et dixièmes.
* `newdevices/activity/ControlerActicity.startTask` utilise une requête de type 12 de 50 octets avec la valeur 74 en position 33. La position 37 sélectionne les ventilateurs (2) ou la température (3). La réponse est limitée à l’adresse IP et à la MAC du boîtier choisi. Son sélecteur est en position 34, ses vitesses en 39 et 44 ou sa température en 35 et 36.

## Vérification hors réseau

`QuadTransportTest` utilise un transport factice, sans ouvrir de socket. Il vérifie la forme des requêtes, les réponses tronquées ou étrangères, la déduplication, les valeurs décodées, les réponses partielles, l’expiration et l’envoi individuel. Il suppose un contrôleur IPv4 privé ou de liaison locale, un ou deux groupes PWM et une à six zones lumineuses. Ces limites découlent du format de la V1.3 et restent à confirmer pour d’autres révisions matérielles.
