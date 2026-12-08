# F1-16 — Guide Posts et PostLikes

Ce document explique le périmètre de Hope dans le module Vidéos, l’état constaté du dépôt et une architecture proposée pour connecter `Post` et `PostLike` à React. Il sert de support de compréhension et de préparation aux questions de revue.

> État relevé le 7 décembre 2026 après récupération des références GitHub avec le VPN. Les constats distants correspondent aux références disponibles au moment de ce fetch.

## 1. Vue générale

Le parcours des données visé est :

```mermaid
flowchart LR
  UI["React : VideoFeed"] --> TS["Pont TypeScript : DTO et événements"]
  TS --> API["Fonctions Kotlin @JsExport"]
  API --> Logic["Logique métier Posts"]
  Logic --> TM["TModeler : Post, PostLike, User"]
  TM --> DB["Base locale du navigateur"]
  Logic --> JSON["Résultats sérialisés en JSON"]
  JSON --> TS
```

React présente les publications et transmet les actions. Kotlin/Wasm applique les règles métier et appelle TModeler. Le pont renvoie à React des données simples, sous forme de DTO JSON. Le guide React/TModeler décrit cette séparation et les limites de l’interface JavaScript/Wasm.

## 2. État Git vérifié

- Branche active : `develop`, commit `e6b13d00e07cc0537d0d23d9f22e8b1f044d10c6`, alignée avec `origin/develop` après un fast-forward autorisé.
- Le pull a ajouté les deux commits du test Git de la PR #17, qui ne modifient que le README racine. Aucun fichier Core n’a changé dans ce pull.
- Modification locale déjà présente avant le pull : le bit exécutable de `core/gradlew` est modifié (`100644` vers `100755`), sans changement de contenu. Cette permission correspond au mode de fichier de `origin/objectif-1/niassediouf-web` ; l’origine de la modification locale n’est pas établie.
- `main` et `origin/main` pointent vers `fc46887` (commit initial) et ne contiennent pas encore `NGomaCore.kt`.
- La référence locale `origin/objectif-1/Dinang-depot` pointe vers `7009e26`, qui fusionne la PR de correction du chargement du Core. Le commit `18b946d` touche le README, `package.json`, `package-lock.json`, `sync-core.mjs`, `tm.ts` et `vite.config.ts`. Il ne modifie pas `NGomaCore.kt`.
- Dans `develop`, `origin/develop` et les branches de correction Core examinées, `NGomaCore.kt` contient encore `note.isave()`. La recherche dans les références récupérées n’a trouvé aucun appel `tms.save` dans ce fichier.
- La branche distante `origin/objectif-1/niassediouf-web` contient un commit non fusionné, `a94ba83`, qui rend `core/gradlew` exécutable, remplace `core:build` par `node scripts/gradle.mjs ...` et ajoute ce script pour choisir le wrapper selon le système d’exploitation. Son changement de mode correspond à celui constaté localement.
- `feat/f1-16-video-hope` et `objectif-1/ange-F1-16` n’apparaissent pas dans les branches distantes récupérées. Aucun checkout n’a été fait ; les branches ont été examinées via leurs références Git.
- La référence locale `origin/objectif-1/ange-F1-15` pointe vers un état F1-15 qui diffère des modèles validés présents dans `develop`. Elle ne constitue pas une base à reprendre telle quelle.

## 3. Modèles concernés

| Modèle | Champs et relations présents sur `develop` |
| --- | --- |
| `Post` | `author: User`, `caption`, `mediaUrl?`, `mediaType?` (`IMAGE` ou `VIDEO`), `time`, `edited` |
| `PostLike` | `post: Post`, `user: User`, `time` |
| `User` | `name`, `bio?`, `joinedAt?` |

Ces modèles héritent de `TModel`. Leur identifiant local existe automatiquement : aucun champ métier `id`, `postId` ou `userId` ne doit être ajouté pour remplacer les relations TModeler. `PostLike` représente un like par une ligne qui relie une publication à un utilisateur. Les modèles actuels ne montrent pas de contrainte composite garantissant seuls l’unicité de cette paire ; l’opération métier doit donc vérifier si le like existe avant d’en créer un.

Le modèle `Comment` d’Ange référence aussi `Post` et `User`, avec un parent `Comment` facultatif. La suppression d’une publication doit donc avoir un comportement convenu pour ses commentaires et ses likes.

## 4. Identifiants locaux et passage Kotlin/Wasm → TypeScript

TModeler fournit `_id` comme clé primaire locale, auto-incrémentée. Sa valeur Kotlin est un `Long`, accessible via `_id_` dans les exemples TModeler. Ce n’est pas un identifiant global de compte ou de serveur.

À la frontière JavaScript :

1. Lire l’identifiant local sur l’objet TModeler, par exemple `post._id_`.
2. Le sérialiser dans le DTO comme identifiant `id` attendu par l’interface React.
3. Transmettre un `Double` Kotlin, qui devient un `number` JavaScript/TypeScript tant que l’entier est sûr (`Number.MAX_SAFE_INTEGER` ou moins). Si cette limite pouvait être dépassée, transmettre l’identifiant comme chaîne.
4. Lorsqu’un identifiant revient de TypeScript, vérifier qu’il est valide avant de le convertir en `Long` et de rechercher l’objet dans TModeler.

Pour un commentaire, `postId` peut être le nom du champ de présentation du DTO ; sa valeur doit toujours être le `_id` de la publication. Dans la base, le lien reste la relation `ModelField(Post::class)`. La même règle s’applique à `authorId` et à la relation `User`.

La constante mock `ME = 1` et les compteurs `nextId` ne conviennent pas au pont réel. L’utilisateur courant doit provenir de la session du module Users/Accounts et de son objet `User` TModeler. Les guides TModeler confirment la distinction entre `_id` local et `id` serveur, ainsi que la conversion des `Long` avant l’export JavaScript : [guide des modèles et opérations](https://github.com/eclipse-tmodeler/tmodeler-kmp/blob/main/docs/01-tmodeler.md) · [guide React/Wasm](https://github.com/eclipse-tmodeler/tmodeler-kmp/blob/main/docs/04-react.md).

## 5. Ce que font actuellement les mocks

`src/lib/bridge.ts` instancie encore `AccountBridgeMock`, `MessagingBridgeMock` et `VideoBridgeMock`.

- **Compte** : connexion et inscription simulées, session dans `localStorage`, utilisateurs d’exemple, mise à jour locale du profil et déconnexion à la suppression.
- **Messagerie** : conversations et messages d’exemple en mémoire ; réponse automatique simulée ; édition, suppression, réactions, états de lecture et options des conversations simulés.
- **Vidéos** : publications, commentaires et likes d’exemple en mémoire ; création, édition, suppression et bascule des likes locales. Le fichier choisi reçoit une URL temporaire `URL.createObjectURL`.
- **Core TModeler** : `App.tsx` appelle `startTModeler()`, mais les écrans utilisent encore les mocks. `NGomaCore.kt` et `tm.ts` exposent toujours l’exemple `Note`, pas les opérations Post/PostLike.

## 6. Contrat React à préserver

L’interface `VideoBridge` dans `src/lib/types.ts` attend les opérations Posts suivantes :

| Opération | Rôle côté écran |
| --- | --- |
| `posts()` | Charger le fil, ordonné du plus récent au plus ancien |
| `userPosts(userId)` | Charger les publications de l’utilisateur indiqué |
| `publish({ caption, file })` | Créer une publication |
| `editPost(postId, caption)` | Modifier une légende |
| `removePost(postId)` | Supprimer une publication |
| `toggleLike(postId)` | Aimer ou ne plus aimer |
| `subscribe(listener)` | Rafraîchir React après un changement |

Le DTO `Post` contient `id`, `authorId`, `caption`, `mediaUrl`, `mediaType`, `time`, `edited` et `likes`. React attend `time` comme nombre de millisecondes et les types de média minuscules (`image`/`video`), tandis que Kotlin utilise `TimeField` et l’énumération `IMAGE`/`VIDEO`. Le pont doit convertir ces valeurs explicitement.

Les signatures actuelles sont synchrones. La mise en œuvre Kotlin doit convenir avec l’équipe de la façon de signaler les résultats, erreurs et mises à jour asynchrones avant de figer le contrat commun.

## 7. Architecture proposée pour le périmètre de Hope

1. **Logique Kotlin** : ajouter des opérations dédiées à Post/PostLike dans une couche métier, sous le contexte de données TModeler (`TGate.data`). Les fonctions exportées JavaScript restent au niveau supérieur avec `@JsExport`.
2. **Lecture** : interroger `Post`, filtrer par la relation `author` pour « Mes vidéos », et charger les `PostLike` liés afin de former `likes` dans le DTO.
3. **Création** : prendre l’utilisateur de session comme auteur, renseigner les champs du modèle, enregistrer avec l’API TModeler confirmée pour la version `1.0.1`, puis renvoyer le `_id_` réellement attribué.
4. **Modification et suppression** : retrouver le modèle par son `_id_`, vérifier que l’utilisateur de session est son auteur, puis appliquer l’action. Pour la suppression, convenir de l’ordre de nettoyage des `PostLike`, `Comment` et `CommentLike` liés.
5. **Like** : rechercher le `PostLike` correspondant à cette relation `Post` et à cette relation `User`. S’il existe, le supprimer ; sinon, créer et enregistrer un `PostLike` lié aux deux objets. Après l’opération, notifier le pont pour que le fil se mette à jour.
6. **Pont TypeScript** : garder un contrat stable avec `VideoFeed`, mapper les réponses JSON en DTO et envoyer les IDs comme nombres sûrs ou chaînes selon le choix d’équipe.

Les fichiers qui méritent une coordination avec Ange sont `src/lib/types.ts`, `src/lib/mock.ts`, `src/lib/bridge.ts`, `src/lib/tm.ts`, `src/components/VideoFeed.tsx` et `NGomaCore.kt`. Le partage d’un petit contrat de DTO et d’un mécanisme de notification limitera les modifications concurrentes. Le groupe Users/Accounts doit aussi confirmer comment récupérer l’utilisateur connecté et son `_id_`.

## 8. Points de coordination et décisions restantes

- **Correction individuelle de `isave()`** : aucune branche distante récupérée ne contenait encore l’appel public demandé. La correction est maintenant appliquée localement sur `feat/f1-16-video-hope` et le build Core avec TModeler `1.0.1` réussit (voir section 13). Le commit nommé « Correction du chargement du core » concerne le chargement web ; il ne modifiait pas `NGomaCore.kt`.
- **Médias** : `Post` ne stocke qu’une URL et un type. `URL.createObjectURL` est temporaire et le pont ne peut pas recevoir un objet `File` Kotlin/Wasm directement. L’équipe doit décider du stockage et de l’obtention d’une URL persistante. Le `README.md` web décrit les médias comme des fichiers TModeler ; la mise en œuvre doit respecter les limites web du moteur.
- **Persistance et partage** : `tmodelerInit(dbName)` initialise le Core local dans le navigateur. Les fichiers présents ne montrent pas de connexion de synchronisation serveur dans ce démarrage. Les données locales ne constituent donc pas encore un fil partagé entre appareils.
- **Suppression** : décider si la suppression Post est physique ou logique et comment elle affecte les modèles Comment/Like.

Le document `NGoma Architecture V1 Dossier Technique.pdf` se présente comme une proposition d’architecture avec des décisions de backend, synchronisation et médias à valider. La spécification de tâche F1-16 reste la référence pour le travail attribué.

## 9. Questions de revue — réponses courtes

**D’où vient l’identifiant d’une publication ?**  
De l’identifiant local `_id` créé par TModeler après l’enregistrement. Le pont ne fabrique pas un second ID.

**Quel type est échangé avec React ?**  
Kotlin stocke l’identifiant en `Long`. Le pont l’exporte comme `Double` vers TypeScript `number` quand la valeur est un entier sûr ; sinon, il l’exporte en chaîne.

**Comment Comment retrouve le Post ?**  
Son DTO reçoit le `_id` local du Post. Le modèle Comment conserve une relation TModeler `ModelField(Post::class)`.

**Comment éviter plusieurs likes du même utilisateur ?**  
Avant de créer un `PostLike`, rechercher la même paire de relations Post/User et basculer entre création et suppression.

**Qui peut modifier ou supprimer un Post ?**  
La logique Kotlin compare l’auteur de la publication avec l’utilisateur authentifié avant d’autoriser l’action.

**Les vidéos publiées sont-elles déjà persistantes ?**  
Non dans le mock actuel : son URL `createObjectURL` est temporaire. Le modèle ne contient qu’une URL ; une solution de stockage média reste à décider.

## 10. Vérifications effectuées

Récupération des branches distantes avec le VPN, fast-forward de `develop` vers `origin/develop`, comparaison des historiques et de `NGomaCore.kt`, lecture des modèles Kotlin, des contrats TypeScript, des mocks, des écrans React et des documents F1-16 fournis. La compilation et la synchronisation exécutées après le correctif sont consignées en section 13. Aucun test automatisé n’a été ajouté ou lancé.

## 11. Comprendre TModeler, les modèles, Kotlin et les DTO

### Où se trouve TModeler dans le projet ?

Le code du projet qui utilise TModeler se trouve dans `objectif-1-messagerie/web/core/` :

- `core/build.gradle.kts` déclare la dépendance `co.tamboai:TModeler:1.0.1` et le générateur KSP `tmodeler-ksp:1.0.1`. Gradle télécharge ces bibliothèques depuis Maven Central lorsqu’il construit le Core.
- `core/src/commonMain/kotlin/.../models/` contient les modèles NGoma (`Post.kt`, `PostLike.kt`, `User.kt`, etc.). Ce sont les définitions métier de NGoma, pas des exemples fournis par TModeler.
- `core/src/commonMain/kotlin/.../NGomaCore.kt` initialise TModeler et expose des fonctions Kotlin/Wasm à React.
- KSP génère la fonction `registerAllTModels()` à partir des modèles déclarés. Le Core est construit pour la cible `wasmJs`, puis le JavaScript/TypeScript peut le charger.

TModeler est le moteur : il fournit `TModel`, les champs typés (`TextField`, `ModelField`, `TimeField`…), les relations, l’accès aux objets enregistrés, les requêtes, et des outils comme `Tms` et `TGate`. Il prend aussi en charge le stockage local ; la synchronisation serveur est une capacité optionnelle. [Guide général TModeler](https://github.com/eclipse-tmodeler/tmodeler-kmp/blob/main/docs/01-tmodeler.md) · [Guide TModeler avec React](https://github.com/eclipse-tmodeler/tmodeler-kmp/blob/main/docs/04-react.md)

### Un modèle est-il un template ?

Un modèle est le schéma réel des données de l’application. Par exemple, la classe `Post` décrit les champs et les relations qu’une publication doit avoir. Chaque objet `Post` créé puis enregistré représente une publication concrète. Une classe de modèle ressemble à la définition d’une table ; un objet enregistré ressemble à une ligne de cette table.

Le modèle de l’exemple `Note` dans `NGomaCore.kt` est bien un exemple de démonstration. Les classes `Post`, `PostLike` et `User` décrivent les données du projet NGoma. Elles sont actuellement déclarées dans le Core, mais les écrans utilisent encore leurs mocks.

### Pourquoi parle-t-on de modèles côté backend ?

Dans une architecture classique, le serveur utilise des modèles pour représenter les objets métier qui sont conservés dans une base de données : leurs attributs, leurs relations et parfois leurs règles. Une publication référence son auteur ; un like relie un utilisateur à une publication. Le modèle donne une forme cohérente à ces données, et la logique applicative effectue ensuite les opérations et applique les droits.

Dans ce dépôt, le terme « backend » peut induire en erreur : le dossier `core` contient le moteur de données et la logique Kotlin, mais sa cible `wasmJs` exécute le Core dans le navigateur. `tmodelerInit(dbName)` initialise le stockage local du navigateur. Le démarrage actuel ne configure pas de connexion serveur ou de synchronisation TBridge. Le guide TModeler distingue lui aussi la base locale et la synchronisation serveur optionnelle.

### Qu’est-ce qu’un DTO ?

DTO signifie *Data Transfer Object* : un objet simple préparé pour transporter des données d’une couche à une autre. Le modèle TModeler porte les objets et relations de stockage ; le DTO ne contient que les valeurs dont React a besoin.

Exemple de DTO de publication envoyé à React :

```json
{
  "id": 42,
  "authorId": 7,
  "caption": "Ma première publication",
  "mediaType": "video",
  "time": 1796664000000,
  "likes": [8, 9]
}
```

Ici, `id: 42` est le `_id` local de `Post`, et `authorId: 7` est le `_id` local de son auteur. Les valeurs de `likes` proviennent des utilisateurs liés par les objets `PostLike`. Ces noms sont pratiques pour React ; ils ne nécessitent pas d’ajouter des colonnes d’identifiants personnalisés aux modèles.

Le DTO simplifie le passage Kotlin/Wasm ↔ JavaScript : React reçoit des nombres, des chaînes, des booléens et du JSON au lieu d’un graphe d’objets TModeler. Dans l’application, `src/lib/types.ts` décrit le DTO TypeScript `Post` et le contrat `VideoBridge`.

### Pourquoi Kotlin si l’application est web ?

Kotlin est souvent utilisé pour Android, mais Kotlin Multiplatform prend aussi en charge le code partagé pour iOS, ordinateur, serveur et web. Dans notre projet, `core/build.gradle.kts` cible `wasmJs` : le compilateur transforme le Core Kotlin en WebAssembly exécutable par le navigateur. React et TypeScript gardent les écrans ; Kotlin/Wasm contient les modèles et opérations TModeler. [Kotlin Multiplatform](https://kotlinlang.org/multiplatform/) · [Kotlin/Wasm](https://kotlinlang.org/docs/wasm-overview.html)

## 12. Message à envoyer à Ange

> Salut Ange ! J’ai actualisé `develop` et vérifié les modèles. On garde les IDs locaux TModeler partout, sans ID métier supplémentaire. En Kotlin, `_id_` est un `Long` ; dans les DTOs React, on le renverra comme `Double`/TypeScript `number` tant qu’il reste un entier sûr, sinon comme chaîne. Ainsi `PostDto.id`, `PostDto.authorId` et le `postId` d’un DTO commentaire seront simplement les `_id` de Post/User.
>
> Dans les modèles, on conserve les relations TModeler : `Post.author`, `PostLike.post`, `PostLike.user`, `Comment.post` et `Comment.author`. Je prends les opérations Post/PostLike ; tu prends Comment/CommentLike. Avant de modifier les fichiers partagés, mettons-nous d’accord sur le format du DTO, les signatures des fonctions Kotlin exportées, la façon de récupérer l’utilisateur connecté et les notifications de rafraîchissement. Il faudra aussi décider ensemble comment supprimer les commentaires et likes lorsqu’un Post est supprimé. La valeur `ME = 1` du mock ne doit pas servir d’identité réelle.

Points de synchronisation à confirmer ensemble :

1. Une seule convention de transmission d’ID (`number` sûr ou chaîne si nécessaire).
2. Une seule forme de DTO pour Post et Comment ; leurs champs `id` restent des projections du `_id`.
3. Une seule source pour l’utilisateur courant, fournie par l’intégration Users/Accounts.
4. Un accord avant les modifications simultanées de `NGomaCore.kt`, `tm.ts`, `types.ts`, `bridge.ts`, `mock.ts` et `VideoFeed.tsx`.
5. Un comportement convenu pour la suppression d’un Post et de ses objets liés.

## 13. Correction `TGate.data` dans `NGomaCore.kt`

Le Team Lead demandait de supprimer `isave()` et d'encapsuler toutes les lectures/écritures TModeler dans `TGate.data`. Sur `feat/f1-16-video-hope` :

1. Dans `NGomaCore.kt`, `createNote` crée et enregistre la `Note` via `Note.tms.save(note)` à l'intérieur de `TGate.data { ... }`.
2. `noteCount(cb: (Double) -> Unit)` lit `Note.tms.all()` dans `TGate.data { ... }` et renvoie le résultat sur le thread principal via `TGate.main { cb(count) }`.
   - *Pourquoi un callback ?* `TGate.dataResult` est une fonction `suspend` ; en Kotlin/Wasm (dans le navigateur), on ne peut pas bloquer le thread JS en attendant une coroutine. Le callback encapsulé en `Promise` dans `src/lib/tm.ts` est le pattern officiel TModeler.

## 14. Implémentation `Post` et `PostLike` (du général au particulier)

### Vue d'ensemble (le général)

L'écran React [`VideoFeed.tsx`](src/components/VideoFeed.tsx) ne connaît pas TModeler : il lit et modifie les publications uniquement à travers l'interface `VideoBridge` ([`src/lib/types.ts`](src/lib/types.ts)).

Le flux complet de bout en bout est désormais :

1. **React (`VideoFeed.tsx`)** appelle `videoBridge.posts()`, `publish()`, `editPost()`, `removePost()` ou `toggleLike()`.
2. **Pont adaptateur (`src/lib/videoBridge.ts`)** : `VideoBridgeTModeler` maintient un cache local des `Post[]` pour répondre de façon synchrone à React (`useBridge`), tout en déléguant les opérations `Post` / `PostLike` au module Wasm et en laissant les commentaires (`Comment` / `CommentLike`, périmètre d'Ange) sur `VideoBridgeMock`.
3. **Chargeur Wasm (`src/lib/tm.ts`)** : encapsule les fonctions `@JsExport` à callback du module Wasm dans des `Promise<Post[] | null>` et notifie `VideoBridgeTModeler` dès que `startTModeler()` a initialisé la base locale.
4. **Façade Wasm (`core/.../NGomaCore.kt`)** : expose les points d'entrée `@JsExport` (`ngomaListPosts`, `ngomaPublishPost`, `ngomaEditPost`, `ngomaRemovePost`, `ngomaTogglePostLike`).
5. **Logique métier (`core/.../PostController.kt`)** : exécute les opérations CRUD TModeler dans `TGate.data { ... }`, sérialise la liste à jour en JSON (`List<PostDto>`) et renvoie ce JSON à JavaScript via `TGate.main { cb(payload) }`.

### Détails techniques (le particulier)

#### Côté Kotlin/Wasm (`PostController.kt`)

- **`context(TmsScope)`** : les extensions TModeler (`all()`, `get()`, `save()`, `delete()`) exigent un récepteur de contexte `TmsScope`, fourni automatiquement dans le bloc `TGate.data { ... }`. Les méthodes privées `getOrCreateUser` et `encodePosts` déclarent `context(TmsScope)` pour pouvoir appeler ces fonctions proprement.
- **Horodatage (`TimeField` ↔ `number`)** : `Post.time_` et `PostLike.time_` utilisent `kotlinx.datetime.LocalDateTime` en UTC (`TimeZone.UTC`) et sont convertis en millisecondes (`Double`) pour correspondre à `Date.now()` côté React.
- **Champs optionnels (`mediaUrl`, `mediaType`)** : en TModeler 1.0.1, les propriétés générées (`mediaUrl_`, `mediaType_`) sont typées non-nullables. `publishPost` n'assigne `mediaUrl_` que si l'URL est non vide, et `mediaType_` uniquement pour `"image"` ou `"video"`. À la lecture, `runCatching` protège les champs non renseignés.
- **Unicité du like (`toggleLike`)** : avant d'enregistrer un `PostLike`, le contrôleur filtre `PostLike.tms.all()` sur la paire `(post._id_, user._id_)`. S'il existe déjà, il est supprimé via `PostLike.tms.delete(true, existing)` ; sinon, un nouveau `PostLike` est sauvegardé.
- **Contrôle d'auteur et suppression en cascade (`editPost`, `removePost`)** : seules les publications dont `post.author_._id_ == authorId` sont modifiables ou supprimables. Lors de `removePost`, les `PostLike`, `Comment` et `CommentLike` associés sont supprimés avant le `Post` afin d'éviter toute référence orpheline.
- **Pont temporaire avec `AccountBridgeMock`** : tant que le module Comptes/Utilisateurs n'est pas encore branché sur TModeler, `getOrCreateUser(userId, fallbackName)` garantit l'existence d'un objet `User` en base locale pour satisfaire la relation obligatoire `ModelField(User::class)`.

#### Côté TypeScript (`tm.ts`, `videoBridge.ts`, `bridge.ts`)

- **`src/lib/bridge.ts`** : `videoBridge` instancie désormais `VideoBridgeTModeler` à la place de `VideoBridgeMock`.
- **Fallback automatique** : si le module Wasm n'est pas encore compilé/copié (`startTModeler()` retourne `false`), `VideoBridgeTModeler` bascule automatiquement sur `VideoBridgeMock` pour ne jamais bloquer l'interface.
- **Rafraîchissement réactif** : dès que `startTModeler()` réussit dans `App.tsx`, `onTModelerReady` déclenche `listPostsFromCore()`, remplit `postsCache` et appelle `emit()` pour rafraîchir `VideoFeed`.

### Questions probables en revue (réponses courtes)

- **Pourquoi `PostController` renvoie-t-il toute la liste `List<PostDto>` à chaque mutation ?**  
  Cela garantit que le cache React reste strictement synchronisé avec l'état réel de la base TModeler (tri par date, IDs `_id_` auto-incrémentés, liste des `likes`), sans logique de fusion dupliquée côté TypeScript.
- **Pourquoi utiliser des callbacks `(String) -> Unit` au lieu de retourner directement les valeurs ?**  
  `TGate.data` exécute les accès base de données de manière asynchrone sous `Mutex` et le navigateur ne permet pas de bloquer le thread principal Wasm/JS. Le callback appelé dans `TGate.main` est le contrat recommandé par le guide React/Wasm de TModeler.
- **Comment cohabitent vos Posts TModeler avec les Commentaires encore mockés d'Ange ?**  
  `VideoBridgeTModeler` gère `posts`, `userPosts`, `publish`, `editPost`, `removePost` et `toggleLike` via Kotlin/Wasm, et délègue uniquement `comments`, `addComment`, `editComment`, `removeComment` et `toggleCommentLike` au mock jusqu'à l'intégration de sa partie.

### Vérifications exécutées

```text
./gradlew :wasmJsBrowserProductionLibraryDistribution
-> BUILD SUCCESSFUL

npm run sync:core
-> core copié dans src/core

npm run build
-> tsc -b && vite build (succès)
```
