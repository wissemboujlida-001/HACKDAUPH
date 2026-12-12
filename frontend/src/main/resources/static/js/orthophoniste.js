// Propositions de l'IA : un clic ajoute la proposition à la liste, que l'orthophoniste valide ensuite.
const modifies = new Set(); // formulaires avec des mots non validés

// Prévient avant de quitter avec des mots non validés
window.addEventListener('beforeunload', event => {
    if (modifies.size) event.preventDefault();
});

function morceau(texte, classe) {
    const span = document.createElement('span');
    span.textContent = texte;
    span.className = classe;
    return span;
}

// Mêmes règles que LecteurProgramme.java : « / » entre les syllabes, (lettre muette) à la fin
function afficherMot(mot) {
    const parties = mot.match(/^([^()]+?)(?:\(([^()\/]+)\))?$/);
    const syllabes = parties ? parties[1].split('/') : [];
    if (!parties || syllabes.includes('')) return [morceau(mot, 'illisible')];
    const resultat = syllabes.map((syllabe, i) => morceau(syllabe, i % 2 ? 'syllabe-impaire' : 'syllabe-paire'));
    if (parties[2]) resultat.push(morceau(parties[2], 'muette'));
    return resultat;
}

document.querySelectorAll('form.programme').forEach(form => {
    const message = form.querySelector('.ia-message');
    const liste = form.querySelector('.ia-liste');
    const exercices = form.querySelector('textarea[name="exercices"]');

    const apercu = form.querySelector('.apercu');

    // Aperçu pendant la saisie. Le serveur refait la vérification à l'enregistrement.
    function afficherApercu() {
        apercu.replaceChildren(...exercices.value.split('\n').filter(ligne => ligne.trim()).map(ligne => {
            const exercice = document.createElement('li');
            ligne.trim().split(/\s+/).forEach(mot => exercice.append(...afficherMot(mot), ' '));
            return exercice;
        }));
    }
    exercices.addEventListener('input', () => {
        modifies.add(form);
        afficherApercu();
    });
    form.addEventListener('submit', () => { modifies.delete(form); });
    afficherApercu();

    function afficherMessage(texte) {
        message.textContent = texte;
        message.classList.remove('hidden');
    }

    function ajouter(proposition, bouton) {
        const debut = exercices.value.trimEnd();
        exercices.value = (debut ? debut + '\n' : '') + proposition;
        modifies.add(form);
        afficherApercu();
        bouton.remove();
        afficherMessage("Ajouté à la liste. Validez-la quand elle est prête.");
    }

    // Mots à revoir du bilan : ils rejoignent la liste de leur langue
    document.querySelectorAll(`.btn-revoir[data-langue="${form.querySelector('input[name="langue"]').value}"]`).forEach(bouton =>
        bouton.addEventListener('click', () => {
            ajouter(bouton.dataset.mot, bouton);
            document.getElementById('revoir-message').textContent = 'Ajouté. Vérifiez la liste dans « Mots », puis validez-la.';
        }));

    form.querySelectorAll('.btn-ia').forEach(bouton => bouton.addEventListener('click', async () => {
        const son = form.querySelector('input[name="son"]').value.trim();
        liste.replaceChildren();
        if (!son) {
            afficherMessage("Indiquez d'abord le son travaillé.");
            return;
        }
        bouton.disabled = true;
        try {
            const corps = new URLSearchParams({ langue: form.querySelector('input[name="langue"]').value, son, type: bouton.dataset.type });
            const reponse = await fetch('/orthophoniste/propositions', { method: 'POST', body: corps });
            if (!reponse.ok) throw new Error('HTTP ' + reponse.status);
            const propositions = await reponse.json();
            afficherMessage(propositions.length
                ? 'Cliquez sur une proposition pour l\'ajouter.'
                : 'Pas de proposition pour ce son dans la démonstration. Vous pouvez écrire vos propres mots.');
            propositions.forEach(proposition => {
                const choix = document.createElement('button');
                choix.type = 'button';
                choix.className = 'bg-white border border-slate-300 hover:border-marque-500 rounded-lg px-3 py-1.5 text-sm font-bold';
                choix.textContent = '+ ' + proposition.replace(/[\/()]/g, '');
                choix.addEventListener('click', () => ajouter(proposition, choix));
                liste.append(choix);
            });
        } catch (erreur) {
            console.error('Propositions indisponibles :', erreur);
            afficherMessage('Les propositions sont indisponibles. Réessayez dans un instant.');
        } finally {
            bouton.disabled = false;
        }
    }));
});
