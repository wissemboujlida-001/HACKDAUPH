# Nutq : ce qui a été fait

Ce fichier résume le travail fait sur l'application le 12 décembre 2026 avec Claude Code : les problèmes corrigés, le fonctionnement actuel, les résultats mesurés et ce qui reste à faire. L'application de départ (interface, listes de mots, moteur, étoiles) existait déjà.

## 1. Où on en est

- L'application fonctionne en français et en arabe sur le PC, à l'adresse `http://localhost:8501`.
- Elle juge le **mot entier**, montre l'erreur **dans le mot**, et baisse le bruit de fond sans changer la voix.
- Les 34 tests automatiques passent (il y en avait 15 au départ).
- **Tout a été testé avec des voix de synthèse. Rien n'a encore été mesuré avec de vraies voix** : c'est la priorité avant la démo.

## 2. Problèmes corrigés

Dans l'ordre où ils sont apparus.

| # | Problème | Cause | Correction |
|---|---|---|---|
| 1 | Message d'erreur, impossible d'enregistrer | Probablement le navigateur : il n'ouvre le micro que sur `localhost` ou en HTTPS, et avec la permission | Pas de changement dans le code : ouvrir `http://localhost:8501` et autoriser le micro |
| 2 | L'ancien enregistrement restait après un changement de mot, et il était noté sur le nouveau mot | Un seul enregistreur pour tous les mots | Un enregistreur différent pour chaque langue, son et mot |
| 3 | Deuxième mot à dire dans l'autre langue (test croisé) | Plus voulu par l'équipe | Enlevé : on choisit une langue et on y reste |
| 4 | La voix réécoutée semblait corrigée | Probablement l'enregistreur : il coupait les aigus, importants pour « s » et « ch » | Enregistrement à 48 kHz, traitements du navigateur désactivés, lecteur « 🎧 Ta voix » qui joue le fichier exact |
| 5 | « chap » et « château » donnaient « Bravo » pour « chapeau » | Seul le son travaillé était vérifié | Tous les sons du mot sont vérifiés |
| 6 | « chap » donnait « Bravo » pour « chat » | Les sons après le mot étaient pris pour du bruit | Un son collé au mot compte comme une faute ; après une pause, il est ignoré |
| 7 | « choix » pour « chat » affichait « postériorisation » | Le « ou » en trop était pris pour un « ch » raté | Le « ch » est reconnu juste et le « ou » est signalé comme ajouté |
| 8 | Le « w » de « choix » était affiché dans « Entendu », mais « Bravo » quand même | Les sons entendus avec peu de certitude n'étaient pas comptés | « Entendu » et le verdict ne se contredisent plus |
| 9 | Trop de messages bleus « je n'ai pas bien entendu » | Une règle de prudence trop sensible | Règle remplacée par le calcul de preuve (partie 3) |
| 10 | Des réponses alors que personne ne parle | Le bruit de la salle était amplifié, et le modèle y « entendait » des sons | L'application vérifie qu'il y a une voix avant d'analyser |
| 11 | On ne voyait pas où était l'erreur | L'erreur était seulement décrite par une phrase | Les lettres fausses, oubliées ou ajoutées sont marquées à leur place dans le mot |
| 12 | Bruit de fond | Aucun nettoyage | Réduction douce, de 8 décibels au plus, sans refabriquer la voix |
| 13 | « achat » et « chant » donnaient « Bravo » pour « chat » | Les sons avant le mot et les voyelles « an, on, in » n'étaient pas vérifiés | Ils le sont maintenant |

Quatre petits défauts ont aussi été corrigés :
- une étoile ne peut plus être gagnée deux fois avec le même enregistrement après un redémarrage ;
- le prénom est nettoyé avant de servir de nom de fichier ;
- les messages à l'enfant utilisent des lettres courantes, pas l'alphabet phonétique ;
- les termes d'orthophonie sont affichés en petit, sous une phrase simple.

**À ne pas refaire :** un premier filtre de bruit avait été essayé puis écarté, car il créait de faux sons quand personne ne parlait. Le filtre actuel est volontairement doux. Le renforcer abîme les « f », « s » et « ch ».

## 3. Comment l'application marche maintenant

1. **Enregistrement** en pleine qualité. L'enfant peut réécouter l'original.
2. **Bruit** : le fond sonore est baissé doucement (`nutq/bruit.py`).
3. **Voix présente ?** Sinon, l'application répond « Je n'ai pas entendu ta voix », sans note.
4. **Sons** : un réseau de neurones, wav2vec2, écrit les sons entendus, par exemple « ʃ a p » (`nutq/recognizer.py`).
5. **Comparaison** avec les sons attendus, un par un (`nutq/align.py`).
6. **Preuve** : pour chaque différence, l'application compare deux versions sur l'enregistrement, par exemple « château » et « chapeau » (`nutq/preuve.py`). Preuve forte : faute. Preuve moyenne : on fait répéter. Preuve faible : on ignore.
7. **Verdict et conseil** : « Bravo » seulement si tous les sons sont bons (`nutq/analyse.py`).
8. **Affichage** : l'erreur est placée sur les bonnes lettres (`nutq/lettres.py`).
9. **Étoiles et progression** (`nutq/jeu.py`, `nutq/bkt.py`).

Le sens des couleurs est expliqué dans le [README](README.md).

## 4. Est-ce un agent, du ML ou du DL ?

**C'est du deep learning (DL), entouré de règles et de calculs classiques. Ce n'est pas un agent.** Le DL est une partie du ML.

| Partie | Type |
|---|---|
| Reconnaissance des sons (wav2vec2) | DL |
| Voix modèle « 🔊 Écoute le modèle » | DL, par un service de Microsoft |
| Progression de l'enfant | modèle bayésien, ML classique |
| Preuve d'une faute | statistiques sur les résultats du DL |
| Bruit, comparaison, conseils, lettres | traitement du signal, algorithmes et règles écrites à la main |

- **Aucun modèle n'a été entraîné par l'équipe.** L'application utilise deux modèles déjà entraînés : environ 94 millions de paramètres pour le français et 316 millions pour l'arabe.
- **Pas un agent**, car un agent choisit lui-même ses actions. Nutq suit toujours les mêmes étapes.

Phrase pour le jury :
> « Nutq reconnaît les sons avec un modèle de deep learning pré-entraîné, puis notre moteur de règles phonétiques trouve l'erreur dans le mot et l'explique. »

## 5. Fichiers changés

| Fichier | Ce qui a changé |
|---|---|
| `app.py` | enregistreur, lecteurs de la voix, erreur dans le mot, nouveaux messages, test croisé enlevé |
| `nutq/bruit.py` | **nouveau** : réduction de bruit |
| `nutq/preuve.py` | **nouveau** : preuve d'une faute |
| `nutq/lettres.py` | **nouveau** : lien entre les lettres et les sons |
| `nutq/analyse.py` | moteur réécrit : tout le mot est jugé |
| `nutq/align.py` | sons ajoutés au début et à la fin du mot |
| `nutq/phonetics.py` | « r » anglais accepté, voyelles « an, on, in », sons doubles de l'arabe |
| `nutq/recognizer.py` | détection de la voix, nettoyage du bruit, probabilités gardées pour la preuve |
| `scripts/test_faisabilite.py` | compte le mot entier |
| `tests/test_moteur.py` | 34 tests |
| `requirements.txt` | Streamlit 1.68 au minimum |
| `README.md` | mode d'emploi, fonctionnement et limites à jour |
| `PROMPT_REBUILD.md` | **nouveau** : tout ce qu'il faut pour reconstruire l'application de zéro |

Non modifiés : les listes de mots, `nutq/bkt.py`, `nutq/jeu.py`, `nutq/lexique.py` et `nutq/voix.py`. `nutq/crosscheck.py` est toujours là, mais l'application ne l'utilise plus.

## 6. Résultats mesurés

Sur des voix de synthèse. Les mêmes exemples ont servi à régler l'application : ces chiffres sont donc un peu optimistes.

| | Français, calme | Français, bruit | Arabe, calme | Arabe, bruit |
|---|---|---|---|---|
| Mot juste → « Bravo » | 90 % | 67 % | 78 % | 47 % |
| Mot juste → signalé faux à tort | 6 % | 20 % | 15 % | 31 % |
| Mot juste → « répète » | 5 % | 13 % | 6 % | 23 % |
| Son remplacé → « Bravo » à tort | 5 % | 9 % | 14 % | 17 % |
| Mots bien lus reconnus dans une phrase | 98 % | 92 % | 77 % | 62 % |

Pour les phrases en arabe, seulement 13 mots ont été mesurés par colonne : ces deux chiffres sont peu précis.

Effet de la dernière correction, au calme : un son remplacé recevait « Bravo » dans 29 % des cas en français et 36 % en arabe. C'est maintenant 5 % et 14 %.

## 7. Ce qui reste à faire

1. **Mesurer avec de vraies voix.** Enregistrer des mots justes et faux dans l'onglet « Collecte de tests », lancer `python scripts/test_faisabilite.py`, puis régler les seuils `PREUVE_…` au début de `nutq/analyse.py`.
2. **Réparer le « Niveau actuel ».** Il reste bloqué sur « ecoute », car l'application n'enregistre que le niveau « mot ». Elle ne choisit pas non plus l'exercice suivant. D'ici là, ne pas présenter la progression comme adaptative.
3. **Écouter la voix modèle française** (`fr-FR-EloiseNeural`). L'analyse entend « chien » quand elle dit « chat ». Si c'est confirmé à l'oreille, une ligne suffit pour la changer dans `nutq/voix.py`.
4. **Prévoir un micro-casque filaire pour la démo.** Une personne qui parle près du micro peut être prise pour l'enfant.
5. **Mettre le projet sous Git.** Aujourd'hui, une mauvaise modification ne peut pas être annulée. Ne jamais y mettre les données ni les voix des enfants.

## 8. Lancer et essayer

1. Double-cliquer sur `lancer.bat`, puis autoriser le micro dans le navigateur.
2. Dans l'onglet « Mot », essayer ces cas :

| Mot affiché | Dire | Résultat attendu |
|---|---|---|
| chapeau | chapeau | « Bravo ! Tout le mot est bien dit. » |
| chapeau | château | le « p » en orange |
| chapeau | chap | « eau » en rouge |
| chat | choix | un petit « +ou » après « ch » |
| chat | chap | un petit « +p » à la fin |
| chat | achat | un petit « +a » au début |
| chat | ne rien dire | « Je n'ai pas entendu ta voix. » |

L'application peut se tromper de lettre, par exemple « +t » au lieu de « +p ». Si un mot est mal jugé, noter le mot et la ligne « Entendu ».
