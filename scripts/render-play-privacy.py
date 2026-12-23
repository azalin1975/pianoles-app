#!/usr/bin/env python3
"""Render a public HTML privacy policy from the five app translations."""

from argparse import ArgumentParser
from html import escape
import json
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[1]
LANGUAGES = {
    "en": ("English", "Privacy contact"),
    "nl": ("Nederlands", "Privacycontact"),
    "de": ("Deutsch", "Datenschutzkontakt"),
    "fr": ("Français", "Contact pour la confidentialité"),
    "es": ("Español", "Contacto de privacidad"),
}


def render_policy(publisher: str, email: str) -> str:
    """Return a self-contained HTML page with the publisher's privacy contact."""
    sections = []
    for code, (language, contact) in LANGUAGES.items():
        path = ROOT / "app/src/main/assets/languages" / f"{code}.json"
        notice = json.loads(path.read_text(encoding="utf-8"))["privacy_notice"]
        intro, *details = notice.split("\n\n")
        heading, intro_body = intro.split("\n", 1)
        paragraphs = [f"<p>{escape(intro_body)}</p>"]
        for detail in details:
            title, body = detail.split("\n", 1)
            paragraphs.append(f"<h3>{escape(title)}</h3>\n<p>{escape(body)}</p>")
        content = "\n".join(paragraphs)
        sections.append(
            f'<section id="{code}" lang="{code}">\n'
            f"<h2>{escape(heading)} · {escape(language)}</h2>\n{content}\n"
            f'<p>{escape(contact)} · {escape(publisher)} · '
            f'<a href="mailto:{escape(email)}">{escape(email)}</a></p>\n</section>'
        )

    links = " · ".join(f'<a href="#{code}" lang="{code}">{language}</a>'
                       for code, (language, _) in LANGUAGES.items())
    return "\n".join([
        '<!doctype html>', '<html lang="en">', '<meta charset="utf-8">',
        '<meta name="viewport" content="width=device-width, initial-scale=1">',
        '<title>PianoLes Privacy Policy</title>',
        '<style>body{font:1rem/1.6 system-ui,sans-serif;max-width:45rem;margin:2rem auto;'
        'padding:0 1rem} section{border-top:1px solid #777;margin-top:2rem}</style>',
        '<main>', '<h1>PianoLes Privacy Policy</h1>', f'<nav>{links}</nav>',
        *sections, '</main>', '</html>',
    ])


def main() -> None:
    """Write HTML to stdout using the real publisher and support address."""
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("--publisher", required=True, help="Name used in the Play listing")
    parser.add_argument("--email", required=True, help="Public contact for privacy inquiries")
    args = parser.parse_args()
    if not args.publisher.strip() or args.email.count("@") != 1 or any(c.isspace() for c in args.email):
        parser.error("Provide a publisher name and a valid privacy contact email address.")
    sys.stdout.write(render_policy(args.publisher, args.email) + "\n")


if __name__ == "__main__":
    main()
