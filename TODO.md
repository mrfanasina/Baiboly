# Baiboly — À faire

Liste des travaux en cours et des chantiers identifiés dans le code et la documentation.
Cochez au fur et à mesure ; chaque entrée indique où le travail se trouve.

---

## 1. En cours — Interface tablette / TV (`feature/tablette-tv-responsive`)

- [x] **Cartes carrées et pavé numérique visible** sur grand écran
      (`FandaharanaActivity`, `item_chapter`, `values` / `values-sw600dp`).
- [x] **Saisie au clavier physique** pour les champs de référence et de numéro.
- [ ] **Vérifier les écrans restants** sur tablette et TV : accueil (`HomeFragment`),
      lecteur (`VersesActivity`), fiche chant, `Litorjia`, notes, réglages.
- [x] **Décider du sort de `bird.jpg`** : fichier retiré (image de banque avec
      filigrane visible, non référencée).
- [x] **Vérifier les libellés renommés** dans `strings.xml` : aucun doublon de nom,
      aucune référence vers un ancien nom (build OK). Les valeurs identiques sous
      des clés différentes sont voulues (une clé par écran).
- [ ] **Mettre à jour README / TUTORIEL** une fois la mise en page grand écran figée.

---

## 2. Playback — réattribution des fichiers audio

- [ ] **Fenêtre « Hanovaana ny sokajy / laharana »** pour réassigner un fichier détecté
      à un chant (sokajy + laharana). TODO présent dans
      `data/playback/PlaybackStore.java`, `data/playback/PlaybackScanner.java`
      et `ui/fihirana/AddPlayBackActivity.java`.
- [ ] **Nettoyer les playbacks orphelins** : retirer de la base les entrées qui pointent
      vers des fichiers disparus du dossier (`PlaybackScanner`, TODO existant).
- [ ] **Rendre la liste `detected_files` actionnable** depuis l'écran d'ajout de playback.

---

## 3. Contenus et navigation

- [ ] **« Tianao indrindra » alimenté par les favoris** — le carrousel de l'accueil
      affiche encore des versets de démonstration, pas les favoris personnels
      (limite documentée dans `TUTORIEL.md`, « Bon à savoir »).
- [ ] **Rendre le calendrier Mofonaina accessible** : `MofonainaCalendarActivity`
      existe mais n'est atteignable que par le bouton calendrier de la liste annuelle.
- [ ] **Solfa** : les chants sans partition intégrée ouvrent une page vide ; prévoir
      un message explicite plutôt qu'un écran blanc.

---

## 4. Performance (suite de `NOTES_ANALYSE_FONCTIONNALITES.md`)

- [ ] **Mesurer sur appareil** les gains déjà appliqués (dictionnaire, lecture biblique,
      navigation du bas) avec `SystemClock.elapsedRealtime()` ; aucune mesure runtime
      n'a été faite jusqu'ici.
- [ ] **Prévisualisation du dictionnaire dans la lecture** sans attendre
      `getLinksForVerse` (découpler annotations et liens).
- [ ] **Conserver les fragments d'onglets vivants** (show/hide) si la latence persiste —
      refonte plus large, à décider avant de commencer.
- [ ] **Cache LRU des rendus de fiches** du dictionnaire par `dictId` (option D non retenue).

---

## 5. Qualité et tests

- [ ] **Tests JVM ciblés** : `DictionaryService.isDictionaryFormAccepted` (cas `Toy`),
      parsing de références (`BibleRefParser`), et logique pure de `ReadingLinks`.
- [ ] **Scénarios de validation** listés en §7 des notes d'analyse à jouer sur appareil
      (fiche `JESOSY KRISTY` id 1780, cas moyens, cycle de vie rapide).
- [ ] **Instrumenter le mode debug** : temps de chargement d'une fiche, temps
      `getWordIndex`, temps de liaison.
