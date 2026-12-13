#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Guide d'installation MLTV (Android TV) — Downloader + alternatives."""
from reportlab.lib.pagesizes import A4
from reportlab.lib.units import mm
from reportlab.lib.colors import HexColor
from reportlab.pdfgen import canvas
from reportlab.pdfbase import pdfmetrics
from reportlab.pdfbase.ttfonts import TTFont
_D = "/usr/share/fonts/truetype/dejavu/"
pdfmetrics.registerFont(TTFont("DV", _D + "DejaVuSans.ttf"))
pdfmetrics.registerFont(TTFont("DVB", _D + "DejaVuSans-Bold.ttf"))
pdfmetrics.registerFont(TTFont("DVO", _D + "DejaVuSans-Oblique.ttf"))

ORANGE = HexColor("#FF7A18")
DARK = HexColor("#1B1B1F")
GREY = HexColor("#444444")
LIGHT = HexColor("#FFF2E8")
MONO = HexColor("#102A43")
W, H = A4
LM, RM = 16 * mm, 16 * mm
TXTW = W - LM - RM
c = canvas.Canvas("Guide-MLTV-AndroidTV.pdf", pagesize=A4)
c.setTitle("Installer MLTV sur Android TV")
y = 0.0

def footer():
    c.setFillColor(LIGHT); c.rect(0, 0, W, 14 * mm, fill=1, stroke=0)
    c.setFillColor(ORANGE); c.setFont("DVB", 9)
    c.drawCentredString(W / 2, 5.5 * mm, "MLTV — lecteur IPTV personnel   •   lien : laimarc.github.io/MLTV/MLTV.apk")

def banner():
    c.setFillColor(ORANGE); c.rect(0, H - 30 * mm, W, 30 * mm, fill=1, stroke=0)
    c.setFillColor(HexColor("#FFFFFF")); c.roundRect(LM, H - 24 * mm, 12 * mm, 12 * mm, 2 * mm, fill=1, stroke=0)
    c.setFillColor(ORANGE)
    p = c.beginPath(); p.moveTo(LM + 4 * mm, H - 21.5 * mm); p.lineTo(LM + 4 * mm, H - 14.5 * mm); p.lineTo(LM + 10 * mm, H - 18 * mm); p.close()
    c.drawPath(p, fill=1, stroke=0)
    c.setFillColor(HexColor("#FFFFFF"))
    c.setFont("DVB", 20); c.drawString(LM + 16 * mm, H - 17 * mm, "MLTV — Installation")
    c.setFont("DV", 10.5); c.drawString(LM + 16 * mm, H - 23 * mm, "Installer l'application sur une box Android TV")

def new_page(first=False):
    global y
    if not first:
        footer(); c.showPage()
    banner(); footer()
    y = H - 38 * mm

def need(space):
    if y - space < 18 * mm:
        new_page()

def wrap(text, font, size, width):
    words = text.split(); lines = []; cur = ""
    for w in words:
        t = (cur + " " + w).strip()
        if c.stringWidth(t, font, size) > width: lines.append(cur); cur = w
        else: cur = t
    if cur: lines.append(cur)
    return lines

def section(title):
    global y
    need(16 * mm)
    c.setFillColor(ORANGE); c.setFont("DVB", 13)
    c.drawString(LM, y, title)
    c.setStrokeColor(ORANGE); c.setLineWidth(1); c.line(LM, y - 2 * mm, W - RM, y - 2 * mm)
    y -= 8 * mm

def step(num, text):
    global y
    lines = wrap(text, "DV", 10.3, TXTW - 9 * mm)
    need(len(lines) * 4.8 * mm + 2 * mm)
    c.setFillColor(ORANGE); c.circle(LM + 2.6 * mm, y + 1.0 * mm, 2.6 * mm, fill=1, stroke=0)
    c.setFillColor(HexColor("#FFFFFF")); c.setFont("DVB", 9)
    c.drawCentredString(LM + 2.6 * mm, y - 0.6 * mm, str(num))
    c.setFillColor(GREY); c.setFont("DV", 10.3)
    for ln in lines:
        c.drawString(LM + 9 * mm, y, ln); y -= 4.8 * mm
    y -= 1.6 * mm

def addr_box(text):
    global y
    need(12 * mm)
    c.setFillColor(HexColor("#F1F5F9")); c.setStrokeColor(HexColor("#CBD5E1"))
    c.roundRect(LM + 9 * mm, y - 6 * mm, TXTW - 9 * mm, 9 * mm, 2 * mm, fill=1, stroke=1)
    c.setFillColor(MONO); c.setFont("Courier-Bold", 12)
    c.drawString(LM + 13 * mm, y - 3 * mm, text)
    y -= 12 * mm

def note(text):
    global y
    lines = wrap(text, "DVO", 9.6, TXTW - 6 * mm)
    need(len(lines) * 4.6 * mm + 3 * mm)
    c.setFillColor(LIGHT); c.roundRect(LM, y - (len(lines) * 4.6 * mm) + 0.5 * mm, TXTW, len(lines) * 4.6 * mm + 3 * mm, 2 * mm, fill=1, stroke=0)
    c.setFillColor(HexColor("#A64B00")); c.setFont("DVO", 9.6)
    yy = y
    for ln in lines:
        c.drawString(LM + 3 * mm, yy, ln); yy -= 4.6 * mm
    y = yy - 2 * mm

new_page(first=True)

section("Methode simple : avec Downloader")
step(1, "Sur la TV, ouvre le Play Store et installe l'application « Downloader » (icone orange).")
step(2, "Ouvre Downloader, tape cette adresse puis valide sur « Go » :")
addr_box("laimarc.github.io/MLTV/MLTV.apk")
step(3, "Si la TV demande d'autoriser les « sources inconnues », choisis « Autoriser » (normal et sans risque).")
step(4, "Si l'ecran « Play Protect — Appli dangereuse bloquee » apparait, choisis « Installer quand meme ». "
        "C'est ton application, elle n'est juste pas verifiee par Google.")
step(5, "Quand le telechargement est fini, appuie sur « Installer », puis « Ouvrir ».")
step(6, "Dans MLTV : ouvre le menu de gauche (fleche GAUCHE), va sur « Reglages » > onglet « Source » > "
        "« Xtream Codes », saisis serveur, utilisateur et mot de passe, puis « Se connecter ». Les chaines s'affichent !")

note("Mises a jour : ensuite, rien a faire — au demarrage MLTV propose tout seul la nouvelle version, il suffit d'accepter.")

section("Si Downloader reste bloque sur « Connecting »")
step(1, "Clé USB (le plus sur) : copie le fichier MLTV.apk sur une cle USB depuis un PC ou un telephone, "
        "branche-la sur la TV, ouvre-la avec un explorateur de fichiers (ex. X-plore), clique sur MLTV.apk puis « Installer ».")
step(2, "TV Bro (un navigateur, sur le Play Store) : ouvre le meme lien, laisse telecharger, "
        "puis clique sur le fichier telecharge pour l'installer. Il se connecte souvent la ou Downloader bloque.")
step(3, "Send Files to TV (si quelqu'un est a cote) : installe l'appli sur le telephone ET la TV, "
        "et envoie le fichier MLTV.apk du telephone vers la TV en wifi.")

section("Sans compte Google (ex. Mi Box S neuve)")
note("Sans compte Google, le Play Store ne fonctionne pas : ni Downloader, ni explorateur de fichiers, ni Send Files to TV. "
     "Le plus simple est donc de creer un compte Google (gratuit) sur la box, au moins pour l'installation.")
step(1, "Le plus simple — creer un compte Google sur la box : Reglages > Comptes et connexion > Ajouter un compte. "
        "C'est gratuit et rapide. Ensuite, suis la methode « avec Downloader » tout en haut de ce guide. "
        "Tu pourras meme retirer le compte apres l'installation si tu veux.")

section("Installer sans aucun compte Google (depuis un PC)")
step(1, "Sur la box : Reglages > Preferences de l'appareil > A propos, puis clique 7 fois de suite sur "
        "« Version » (ou « Build ») pour activer le mode developpeur.")
step(2, "Reviens dans Reglages > Preferences de l'appareil > Options pour les developpeurs, "
        "et active « Debogage USB » (et « Debogage sans fil » / « ADB par reseau » s'il existe).")
step(3, "Note l'adresse IP de la box : Reglages > Reseau et Internet (exemple : 192.168.1.50).")
step(4, "Sur un PC, telecharge le fichier MLTV.apk depuis laimarc.github.io/MLTV/MLTV.apk, "
        "puis installe « platform-tools » de Google (il contient l'outil « adb »). "
        "Ouvre un terminal dans le dossier du telechargement et tape :")
addr_box("adb connect 192.168.1.50:5555")
step(5, "Sur la TV, accepte la demande d'autorisation de connexion qui s'affiche, puis lance l'installation :")
addr_box("adb install MLTV.apk")
note("Remplace 192.168.1.50 par l'adresse IP reelle de ta box. Une fois MLTV installe, les mises a jour se font toutes seules "
     "dans l'appli : plus besoin du PC.")

footer()
c.showPage()
c.save()
print("OK")
