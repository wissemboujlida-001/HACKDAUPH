"""Aperçu statique de Nutq pour GitHub Pages.

Le site est fait de modèles Thymeleaf : seul le serveur Spring Boot produit le vrai HTML. Ce script interroge le
site lancé en démonstration (sans moteur IA, base en mémoire, comptes de démonstration), enregistre les pages
telles que le serveur les rend, copie les fichiers statiques et corrige les liens pour l'adresse GitHub Pages
(/HACKDAUPH/...). Le rendu est donc celui du test local dans VS Code.

Ce n'est qu'un aperçu : sans serveur, les formulaires, le micro et l'analyse de la voix ne marchent pas. Un bandeau
le dit sur chaque page, et une page absente de l'aperçu affiche 404.html, qui l'explique aussi.

Utilisation (bibliothèque standard seulement) :
    python3 frontend/scripts/pages_statiques.py --serveur http://localhost:8080 --base /HACKDAUPH/ --sortie _site
"""
from __future__ import annotations

import argparse
import html
import http.cookiejar
import re
import shutil
import sys
import urllib.parse
import urllib.request
from pathlib import Path

STATIQUE = Path(__file__).resolve().parents[1] / "src" / "main" / "resources" / "static"
DEPOT = "https://github.com/wissemboujlida-001/HACKDAUPH"

# Qui se connecte, et quelles pages il voit. Comptes et enfants de démonstration (données inventées).
VISITES = [
    (None, ["/", "/connexion", "/inscription", "/enfant/entree"]),
    (("parent", "/connexion", {"identifiant": "parent", "motDePasse": "exemple-parent", "espace": "parent"}),
     ["/parents", "/parents/orthophonistes", "/parents/inscription"]),
    (("orthophoniste", "/connexion",
      {"identifiant": "orthophoniste", "motDePasse": "exemple-orthophoniste", "espace": "orthophoniste"}),
     ["/orthophoniste", "/orthophoniste/profil", "/orthophoniste/patients/p2", "/orthophoniste/patients/p2/bilan"]),
    (("enfant", "/enfant/entree", {"identifiant": "lina-5308"}), ["/enfant", "/exercice"]),
]

BANDEAU = """<div id="apercu-statique" role="note" style="position:sticky;top:0;z-index:9999;background:#1e3a5f;color:#fff;
font:600 14px/1.4 system-ui,sans-serif;padding:8px 16px;text-align:center">
Aperçu de Nutq avec des données inventées. Ici, les boutons, le micro et l'analyse de la voix ne marchent pas :
l'application a besoin de son serveur. <a href="{depot}" style="color:#ffd166;text-decoration:underline">Code et
lancement : le dépôt GitHub</a>.</div>
<script>document.addEventListener('submit', function (e) {{ e.preventDefault();
document.getElementById('apercu-statique').scrollIntoView(); }}, true);</script>"""

PAGE_ABSENTE = """<!DOCTYPE html><html lang="fr"><head><meta charset="utf-8"><title>Nutq — page du serveur</title>
<meta name="viewport" content="width=device-width,initial-scale=1"></head>
<body style="font:16px/1.6 system-ui,sans-serif;max-width:40rem;margin:4rem auto;padding:0 1rem;color:#1f2937">
<h1>Cette page a besoin du serveur Nutq</h1>
<p>Ce site est un aperçu : il montre quelques pages de Nutq, avec des données inventées. Les autres pages,
la connexion, le micro et l'analyse de la voix ont besoin de l'application (Spring Boot et le moteur IA Python).</p>
<p><a href="{base}">Retour à l'accueil de l'aperçu</a> · <a href="{depot}">Lancer Nutq : voir le dépôt</a></p>
</body></html>"""

ATTRIBUT = re.compile(r'\b(href|src|action|data-src)="(/[^"]*)"')


def ouvreur() -> urllib.request.OpenerDirector:
    """Un navigateur minimal : il garde son cookie de session."""
    return urllib.request.build_opener(urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))


def fichier_de(chemin: str) -> str:
    """/parents -> parents/index.html ; / -> index.html"""
    propre = chemin.strip("/")
    return f"{propre}/index.html" if propre else "index.html"


def corriger_liens(page: str, base: str, enregistrees: set[str]) -> str:
    """Les liens absolus du serveur (/css/..., /parents) deviennent des liens sous l'adresse GitHub Pages."""
    def remplacer(m: re.Match) -> str:
        attribut, valeur = m.group(1), html.unescape(m.group(2))
        if valeur.startswith("//"):
            return m.group(0)
        chemin, _, reste = valeur.partition("#")
        chemin = chemin.split("?", 1)[0] or "/"                  # pas de paramètres sur un site statique
        ancre = f"#{reste}" if reste else ""
        if chemin in enregistrees:
            cible = base + (chemin.strip("/") + "/" if chemin != "/" else "")
        else:
            cible = base + chemin.lstrip("/")                    # fichier statique, ou page absente : 404.html
        return f'{attribut}="{html.escape(cible + ancre, quote=True)}"'
    return ATTRIBUT.sub(remplacer, page)


def ajouter_bandeau(page: str) -> str:
    m = re.search(r"<body[^>]*>", page, flags=re.I)
    bandeau = BANDEAU.format(depot=DEPOT)
    return page[:m.end()] + bandeau + page[m.end():] if m else bandeau + page


def preparer_apercu(page: str) -> str:
    """Les formulaires et l’enregistreur appartiennent au serveur, même si JavaScript est désactivé."""
    page = re.sub(r'(<head\b[^>]*>)', r'''\1<meta http-equiv="Content-Security-Policy" content="form-action 'none'">''', page, count=1)
    page = re.sub(r'<script\b[^>]*\bsrc="/(?:js/exercice|nutq/enregistreur/nutq-enregistreur)\.js"[^>]*></script>', '', page)
    page = re.sub(r'\s(?:nonce|data-seance)="[^"]*"', '', page)
    return re.sub(r'<input\b[^>]*\bname="seance"[^>]*>', '', page)


def main() -> int:
    p = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    p.add_argument("--serveur", default="http://localhost:8080")
    p.add_argument("--base", default="/HACKDAUPH/", help="chemin du site GitHub Pages, avec / au début et à la fin")
    p.add_argument("--sortie", default="_site")
    a = p.parse_args()
    base = "/" + a.base.strip("/") + "/" if a.base.strip("/") else "/"
    sortie = Path(a.sortie)
    if sortie.exists():
        shutil.rmtree(sortie)
    shutil.copytree(STATIQUE, sortie)

    enregistrees = {chemin for _, chemins in VISITES for chemin in chemins}
    pages: dict[str, str] = {}
    for qui, chemins in VISITES:
        navigateur = ouvreur()
        if qui:
            nom, adresse, champs = qui
            corps = urllib.parse.urlencode(champs).encode()
            requete = urllib.request.Request(a.serveur + adresse, data=corps, headers={"Origin": a.serveur})
            navigateur.open(requete, timeout=30).read()
        for chemin in chemins:
            reponse = navigateur.open(a.serveur + chemin, timeout=30)
            arrivee = urllib.parse.urlparse(reponse.geturl()).path or "/"
            if arrivee != chemin:
                print(f"ERREUR : {chemin} a renvoyé vers {arrivee} (connexion refusée ?)", file=sys.stderr)
                return 1
            pages[chemin] = reponse.read().decode("utf-8")

    for chemin, page in pages.items():
        cible = sortie / fichier_de(chemin)
        cible.parent.mkdir(parents=True, exist_ok=True)
        cible.write_text(ajouter_bandeau(corriger_liens(preparer_apercu(page), base, enregistrees)), encoding="utf-8")
    (sortie / "404.html").write_text(PAGE_ABSENTE.format(base=base, depot=DEPOT), encoding="utf-8")
    (sortie / ".nojekyll").write_text("", encoding="utf-8")
    print(f"{len(pages)} pages enregistrées dans {sortie} (adresse de base : {base})")
    return 0


if __name__ == "__main__":
    sys.exit(main())
