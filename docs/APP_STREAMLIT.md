# Nutq (نُطق) — coach de prononciation et de lecture (français / arabe)

L'enfant lit un mot ou une phrase à voix haute. Nutq vérifie **tout le mot**, montre
**à quel endroit du mot** est l'erreur, explique **pourquoi** (traits articulatoires), et donne un conseil.
On choisit une langue, français ou arabe, et tout l'exercice se fait dans cette langue.
Ne pose aucun diagnostic, ne remplace pas l'orthophoniste.

## 1. Installation (VS Code, Windows)

Ouvrir le dossier dans VS Code, puis dans le terminal (`Ctrl+ù`) :

```powershell
python -m venv .venv
.venv\Scripts\activate
pip install -r requirements.txt
```

Dans VS Code : `Ctrl+Maj+P` → « Python: Select Interpreter » → choisir `.venv`.

Vérifier le moteur (sans audio, quelques secondes) :

```powershell
python tests/test_moteur.py
```

## 2. Lancer l'application

```powershell
streamlit run app.py
```

Le premier enregistrement télécharge le modèle de sons (français ~0,4 Go, arabe ~1,2 Go, une seule fois).
Le micro fonctionne dans le navigateur ouvert par Streamlit, sur `http://localhost` (ou en HTTPS).
Parlez près du micro, dans une pièce calme.

### Ce que l'enfant voit

| Dans le mot | Veut dire | Exemple pour « chapeau » / « chat » |
|---|---|---|
| vert | bien dit | |
| orange, souligné | un son à la place d'un autre | « château » : cha**p**eau |
| rouge, pointillé | son oublié | « chap » : chap**eau** |
| petit « +p » violet | son ajouté | « chap » pour « chat » : chat **+p** |
| gris, tirets | pas sûr d'avoir bien entendu : on fait répéter | |

### Comment Nutq juge un mot

1. **Bruit** : le bruit de fond est baissé doucement (8 dB au plus), la voix n'est pas refabriquée.
   L'enregistrement d'origine reste disponible dans le lecteur « Ta voix ».
2. **Sons** : le modèle écrit les sons entendus, puis on les aligne avec les sons attendus.
3. **Preuve** : pour chaque différence, on compare les deux versions (« ch a t eau » ou « ch a p eau »)
   sur l'enregistrement. Preuve forte : faute. Preuve moyenne : on fait répéter. Preuve faible : on ignore.
4. **Verdict** : « Bravo » seulement si **tous** les sons du mot sont bons.

## 3. TEST DE FAISABILITÉ (cette nuit)

1. Onglet **Collecte de tests** : pour chaque son, enregistrez le mot **correctement**,
   puis **avec l'erreur imitée** (« sat » pour « chat », سَمْس pour شَمْس…),
   en indiquant le son prononcé à la place. Visez ~20 fichiers par langue, plusieurs voix.
2. Lancez :
   ```powershell
   python scripts/test_faisabilite.py
   ```
3. Critère : **≥ 70 % des erreurs détectées** et **≤ 20 % de fausses alertes**.
   Sinon, ne garder dans la démo que les sons les mieux reconnus.

## 4. Le jeu et les vidéos modèles

- **Jeu** (`nutq/jeu.py`) : 1 ⭐ par mot entièrement bien dit (1 ⭐ par mot bien lu dans une phrase).
  Coffres à 5, 15, 30, 50 et 80 étoiles. On ne perd **jamais** d'étoile ;
  un même enregistrement ne rapporte qu'une fois. Onglet « Mon trésor ».
- **Vidéo « Regarde comment on fait »** : dans `data/lexique_fr.json` ou `data/lexique_ar.json`,
  ajouter dans le son voulu :
  ```json
  "video": "data/videos/ch_fr.mp4",
  "video_source": "Vidéo générée par IA – Nutq"
  ```
  (un fichier local dans `data/videos/`, ou un lien YouTube intégré avec sa source).

## 5. Structure

| Fichier | Rôle | Personne |
|---|---|---|
| `data/lexique_fr.json`, `data/lexique_ar.json` | mots et phrases par son, prononciation attendue écrite en API | 1 |
| `nutq/bruit.py` | réduction de bruit douce, sans changer la voix | 2 |
| `nutq/recognizer.py` | audio → sons (wav2vec2 phonèmes), avec probabilité et instants | 2 |
| `nutq/preuve.py` | force de la preuve d'une faute, calculée sur l'enregistrement | 2 |
| `nutq/phonetics.py` | normalisation des symboles, traits articulatoires, coûts | 3 |
| `nutq/align.py` | alignement attendu / entendu (Needleman-Wunsch) | 3 |
| `nutq/analyse.py` | classement des erreurs, conseils, analyse mot et phrase, seuils | 3 |
| `nutq/lettres.py` | quelles lettres écrivent quel son, pour montrer l'erreur dans le mot | 3 |
| `nutq/crosscheck.py` | test croisé français / arabe (non utilisé dans l'application) | 3 |
| `nutq/bkt.py` | modèle de l'enfant (BKT : articulation commune + lecture par langue) | 4 |
| `nutq/jeu.py` | étoiles et coffres | 4 |
| `app.py` | interface (mot, phrase, trésor, collecte) | 5 |
| `scripts/test_faisabilite.py` | évaluation : détection, diagnostic, fausses alertes | 6 |

## 6. À faire

- [ ] Personne 1 : compléter les listes (3 mots par position : début / milieu / fin)
- [ ] Personne 2 : ajouter Whisper pour les mots sautés / mal lus dans les phrases
- [ ] Personne 3 : calibrer les seuils `PREUVE_…` (début de `nutq/analyse.py`) avec les résultats du test sur de vraies voix
- [ ] Personne 4 : escalier de progression + choix de l'exercice suivant
- [ ] Personne 5 : **double schéma de la bouche** (SVG) pour chaque son du prototype
- [ ] Personne 6 : tableau de bord orthophoniste + métriques pour le pitch

## 7. Règles de l'équipe

- Données d'enfants et enregistrements : **jamais** sur GitHub ni envoyés à une API
  (voir `.gitignore`). Pour la démo : uniquement les voix de l'équipe.
- Aucune clé API dans le code : fichier `.env` (ignoré par Git).
- Règle de sécurité du moteur : **dans le doute, on fait répéter, on ne corrige pas.**

## 8. Limites connues

- Les seuils ont été réglés sur des **voix de synthèse**. Aucun chiffre n'a encore été mesuré sur de vraies voix :
  les voix d'enfants seront plus difficiles à reconnaître.
- Mesure sur ces voix de synthèse (les mêmes que pour le réglage, donc un peu optimiste) :

  | Mots isolés | Français, calme | Français, bruit | Arabe, calme | Arabe, bruit |
  |---|---|---|---|---|
  | Mot juste signalé faux à tort | 6 % | 20 % | 15 % | 31 % |
  | Mot juste, mais « répète » | 5 % | 13 % | 6 % | 23 % |
  | Son remplacé, mais « Bravo » quand même | 5 % | 9 % | 14 % | 17 % |

- Le modèle arabe est nettement moins précis que le modèle français.
- La réduction de bruit baisse un bruit régulier (ventilateur, souffle), **pas les voix des autres** :
  une personne qui parle près du micro peut être prise pour l'enfant.
- En arabe, une voyelle brève oubliée ou ajoutée n'est pas signalée.
- Prototype limité à 6 sons robustes par langue ; emphatiques arabes (ص ض ط ظ) et
  déformations fines (zozotement) : plus tard.
- L'arabe doit être **voyellé** ; la prononciation attendue est écrite à la main.

## Suivi des patients (séances)

L'onglet « Suivi orthophoniste » montre aussi **les lettres difficiles** (pour chaque lettre : combien de fois
dite, combien de fois fausse, ce que l'enfant dit à la place, l'évolution entre la première et la dernière
séance) et **les fautes les plus fréquentes** (« ch » dit « s » — 7 fois, avec les mots concernés).

- **Chaque essai est enregistré tout de suite** dans `data/enfants/<prénom>_suivi/` : rien n'est perdu si le navigateur est fermé.
- **🔚 Terminer la séance** (barre de gauche) clôt la visite et affiche son résumé : essais, % réussis, durée, sons travaillés.
- Une séance laissée ouverte (navigateur fermé sans cliquer) est **clôturée automatiquement** à la visite suivante.
- Onglet **Suivi orthophoniste** : toutes les séances d'un patient, progression par son d'une séance à l'autre,
  erreurs les plus fréquentes, détail de chaque essai, **notes de l'orthophoniste** et export CSV.
- Ces fichiers sont des données de santé d'enfants : ils restent sur l'ordinateur et ne vont jamais sur GitHub
  (`data/enfants/` est dans `.gitignore`).

## Vidéo après une erreur

- **📺 Vidéo YouTube lue directement** (`nutq/youtube.py`) : après une erreur, l'application montre une vidéo
  qui explique comment bien prononcer le son. Elle est lue dans le lecteur YouTube (jamais téléchargée, titre affiché).
  - d'abord la vidéo choisie par l'orthophoniste pour ce son (onglet « Suivi orthophoniste »), s'il y en a une ;
  - sinon la vidéo du catalogue (plus précise en arabe pour ر, ك, ج, س selon le son dit à la place) ;
  - sinon une vidéo générale d'orthophoniste sur l'articulation.
- Il faut une connexion internet pour lire la vidéo.
- `demo_bouche.html` : exemples à ouvrir dans Chrome (pratique pour le pitch).

## 🎥 Vidéo de la bouche (pour l'orthophoniste)

Pendant les exercices Mot et Phrase, l'enfant peut être filmé pour que l'orthophoniste revoie le mouvement
de la bouche, essai par essai, dans l'onglet « Suivi orthophoniste » (« 🎥 Revoir la bouche de l'enfant »).

- **Accord écrit du parent ou tuteur obligatoire** : barre latérale → « Enregistrer l'accord du parent ».
  Sans accord, la caméra ne s'ouvre jamais. L'accord peut être retiré.
- **La bouche est trouvée automatiquement** (MediaPipe Face Mesh, licence Apache 2.0, exécuté dans le navigateur,
  fichiers du modèle inclus dans `nutq/composants/camera_bouche/` : fonctionne sans internet). Le cadre vert suit
  les lèvres ; **seule cette zone est enregistrée**, jamais le visage entier. Les points du visage ne sont pas gardés.
- **Tout reste sur cet ordinateur** (`data/enfants/<prénom>_suivi/videos/`, exclu de GitHub) : aucune vidéo
  n'est envoyée à un service extérieur. Bouton « 🗑️ Supprimer les vidéos » dans le Suivi.
- Le son de l'essai est enregistré en même temps (WAV) et analysé exactement comme avec le micro seul.
- Code : `nutq/camera.py` et `nutq/composants/camera_bouche/index.html` (caméra du navigateur, rien à installer en Python).
