#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Mode d'emploi détaillé MLTV (PDF multi-pages, étape par étape)."""
from reportlab.lib.pagesizes import A4
from reportlab.lib.units import mm
from reportlab.lib.colors import HexColor
from reportlab.pdfgen import canvas
from reportlab.pdfbase import pdfmetrics
from reportlab.pdfbase.ttfonts import TTFont
_D="/usr/share/fonts/truetype/dejavu/"
pdfmetrics.registerFont(TTFont("DV", _D+"DejaVuSans.ttf"))
pdfmetrics.registerFont(TTFont("DVB", _D+"DejaVuSans-Bold.ttf"))
pdfmetrics.registerFont(TTFont("DVO", _D+"DejaVuSans-Oblique.ttf"))


ORANGE = HexColor("#FF7A18")
DARK = HexColor("#1B1B1F")
GREY = HexColor("#444444")
LIGHT = HexColor("#FFF2E8")
W, H = A4
LM, RM = 16*mm, 16*mm
TXTW = W - LM - RM

c = canvas.Canvas("Mode-emploi-MLTV.pdf", pagesize=A4)
y = 0.0

def footer():
    c.setFillColor(LIGHT); c.rect(0, 0, W, 14*mm, fill=1, stroke=0)
    c.setFillColor(ORANGE); c.setFont("DVB", 9)
    c.drawCentredString(W/2, 5.5*mm, "MLTV — lecteur IPTV personnel   •   installation : laimarc.github.io/MLTV/MLTV.apk")

def banner():
    c.setFillColor(ORANGE); c.rect(0, H - 30*mm, W, 30*mm, fill=1, stroke=0)
    c.setFillColor(HexColor("#FFFFFF")); c.roundRect(LM, H - 24*mm, 12*mm, 12*mm, 2*mm, fill=1, stroke=0)
    c.setFillColor(ORANGE)
    p = c.beginPath(); p.moveTo(LM+4*mm, H-21.5*mm); p.lineTo(LM+4*mm, H-14.5*mm); p.lineTo(LM+10*mm, H-18*mm); p.close()
    c.drawPath(p, fill=1, stroke=0)
    c.setFillColor(HexColor("#FFFFFF"))
    c.setFont("DVB", 20); c.drawString(LM+16*mm, H - 17*mm, "MLTV — Mode d'emploi")
    c.setFont("DV", 10.5); c.drawString(LM+16*mm, H - 23*mm, "Se servir de l'application sur Android TV (a la telecommande)")

def new_page(first=False):
    global y
    if not first:
        footer(); c.showPage()
    banner(); footer()
    y = H - 38*mm

def need(space):
    if y - space < 18*mm:
        new_page()

def wrap(text, font, size, width):
    words = text.split(); lines=[]; cur=""
    for w in words:
        t=(cur+" "+w).strip()
        if c.stringWidth(t,font,size) > width: lines.append(cur); cur=w
        else: cur=t
    if cur: lines.append(cur)
    return lines

def section(title):
    global y
    need(16*mm)
    c.setFillColor(ORANGE); c.setFont("DVB", 13)
    c.drawString(LM, y, title)
    c.setStrokeColor(ORANGE); c.setLineWidth(1); c.line(LM, y-2*mm, W-RM, y-2*mm)
    y -= 8*mm

def step(num, text):
    global y
    lines = wrap(text, "DV", 10.3, TXTW-9*mm)
    need(len(lines)*4.8*mm + 2*mm)
    # pastille numéro
    c.setFillColor(ORANGE); c.circle(LM+2.6*mm, y+1.0*mm, 2.6*mm, fill=1, stroke=0)
    c.setFillColor(HexColor("#FFFFFF")); c.setFont("DVB", 9)
    c.drawCentredString(LM+2.6*mm, y-0.6*mm, str(num))
    c.setFillColor(GREY); c.setFont("DV", 10.3)
    for i,ln in enumerate(lines):
        c.drawString(LM+9*mm, y, ln); y -= 4.8*mm
    y -= 1.6*mm

def note(text):
    global y
    lines = wrap(text, "DVO", 9.6, TXTW-6*mm)
    need(len(lines)*4.6*mm + 3*mm)
    c.setFillColor(LIGHT); c.roundRect(LM, y-(len(lines)*4.6*mm)+0.5*mm, TXTW, len(lines)*4.6*mm+3*mm, 2*mm, fill=1, stroke=0)
    c.setFillColor(HexColor("#A64B00")); c.setFont("DVO", 9.6)
    yy = y
    for ln in lines:
        c.drawString(LM+3*mm, yy, ln); yy -= 4.6*mm
    y = yy - 2*mm

new_page(first=True)

section("1. Le menu de gauche")
step(1, "Depuis la liste des chaines, appuie sur GAUCHE : le menu s'ouvre — a gauche les boutons "
        "(Rechercher, Films, Series, A rappeler, Reglages), a droite les bouquets (categories).")
step(2, "Sur les boutons : HAUT / BAS circulent (ca boucle du dernier au premier). DROITE passe aux bouquets.")
step(3, "Sur les bouquets : HAUT / BAS choisissent, OK ouvre. La touche DROITE (ou RETOUR) referme le menu.")

section("2. Se connecter (une seule fois)")
step(1, "Ouvre le menu de gauche (etape 1) et choisis « Reglages ».")
step(2, "Dans l'onglet « Source », choisis « Xtream Codes ».")
step(3, "Saisis le serveur, l'utilisateur et le mot de passe de ton abonnement, puis « Se connecter ».")
step(4, "Les chaines se chargent. C'est enregistre : tu n'auras plus a le refaire.")

section("3. Regarder une chaine en direct")
step(1, "Dans la liste des chaines, monte / descends avec HAUT et BAS.")
step(2, "Un 1er appui sur OK lance la chaine dans l'apercu (en haut de la liste).")
step(3, "Un 2e appui sur OK passe en PLEIN ECRAN.")
step(4, "En plein ecran : HAUT / BAS zappe de chaine ; OK (ou GAUCHE) revient a la liste.")
note("L'application rouvre toujours sur la derniere chaine regardee. Le defilement de la liste boucle "
     "(apres la derniere chaine on repart a la premiere) et reste dans la liste.")

section("4. Choisir une chaine par son numero")
step(1, "Tape simplement le numero sur la telecommande : la chaine a cette position dans la liste est selectionnee.")
step(2, "Exemple dans les Favoris (numerotes 1, 2, 3...) : « 1 » = 1re favorite, « 12 » = 12e. Marche aussi en plein ecran.")

section("5. Changer de bouquet (categorie)")
step(1, "Ouvre le menu (GAUCHE), passe aux bouquets (touche DROITE), choisis-en un avec HAUT / BAS puis OK.")
step(2, "« Tout » = toutes les chaines ; « ★ Favoris » = tes favorites (numerotees 1, 2, 3...).")

section("6. Gerer une chaine (appui long)")
step(1, "Sur une chaine, fais un appui LONG sur OK : un menu propose Favoris, Deplacer, Masquer.")
step(2, "« Ajouter / Retirer des favoris » : la chaine va (ou sort) de la categorie ★ Favoris.")
step(3, "« Deplacer » : puis HAUT / BAS pour la ranger, OK pour valider.")
step(4, "« Masquer » : la cache de la liste. Pour la re-afficher : Reglages > Source > « Chaines masquees ».")

section("7. Verrouiller un bouquet par un code")
step(1, "Dans le menu, sur un bouquet, fais un appui LONG sur OK : choisis « 🔒 Verrouiller ».")
step(2, "La 1re fois, l'appli te demande de creer un code a 4 chiffres. Note-le : il n'y a pas de recuperation.")
step(3, "Un cadenas apparait devant le bouquet. A son ouverture, le code sera demande (memorise jusqu'a la fermeture de l'appli).")
step(4, "Pour retirer le verrou : appui LONG sur le bouquet > « 🔓 Deverrouiller » (code demande).")
note("Le meme code protege tous les bouquets verrouilles. Les chaines restent accessibles via « Tout ».")

section("8. Rechercher une chaine")
step(1, "Ouvre le menu de gauche (GAUCHE) et choisis « 🔍 Rechercher ».")
step(2, "Tape le nom (ou une partie) : la liste se filtre dans toutes les chaines.")

section("9. Le guide des programmes")
step(1, "Depuis la liste, appuie sur DROITE pour entrer dans la grille des programmes de la chaine.")
step(2, "Chaque programme affiche son horaire (et la date devant l'horaire quand ce n'est pas aujourd'hui).")
step(3, "Le defilement reste dans le guide. La touche GAUCHE en sort et revient a la chaine en cours.")

section("10. Replay : revoir une emission passee")
step(1, "Dans la grille des programmes, descends vers une emission deja diffusee.")
step(2, "Les emissions rejouables portent une petite icone : selectionne-en une et appuie sur OK.")
note("Le nombre de jours disponibles en replay depend de ton fournisseur (souvent 1 a 7 jours).")

section("11. Rappels de programme")
step(1, "Dans le guide, va sur un programme A VENIR et fais un appui LONG sur OK : choisis « A rappeler ».")
step(2, "A l'heure dite, une fenetre « Rappel » s'affiche : « Regarder » bascule sur la chaine, « Plus tard » ferme.")
step(3, "Retrouve et gere tous tes rappels via le menu de gauche > « A rappeler ».")
note("Le rappel s'affiche tant que MLTV est ouverte (liste ou plein ecran).")

section("12. Films et Series (a la demande)")
step(1, "Dans le menu de gauche, ouvre « Films » ou « Series ».")
step(2, "Navigation : touche RETOUR pour sortir, touche GAUCHE pour les categories ; « ★ A regarder » est l'une des categories.")
step(3, "Le bouton « ⇅ Trier » (en haut a droite) classe les titres par date d'ajout, note ou nom (choix memorise).")
step(4, "OK sur un titre ouvre sa fiche : « Lire » (reprend ou tu t'es arrete), « + A regarder », « Bande-annonce » si dispo.")
step(5, "Les films et episodes deja termines portent une coche verte « Deja vu ».")
note("Pendant la lecture, le bouton sous-titres (CC, a cote de la roue dentee) choisit la langue ou les desactive.")

section("13. Reglages (menu de gauche > Reglages)")
step(1, "Onglets a gauche : Source (M3U / Xtream), Fluidite (Equilibre / Confort / Maxi si l'image coupe), Theme (8 couleurs).")
step(2, "Plus bas : « Chaines masquees » (restaurer / ranger) et « Verifier les mises a jour ».")

section("14. Mises a jour")
step(1, "Au demarrage, si une nouvelle version existe, MLTV propose de l'installer : il suffit d'accepter.")
step(2, "Tu peux aussi verifier a tout moment : Reglages > « Verifier les mises a jour ».")

footer()
c.showPage()
c.save()
print("OK")
