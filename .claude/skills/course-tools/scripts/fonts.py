"""fonts.py: finds a UI font that draws Latin and IPA on Windows, macOS and Linux. `from fonts import FB, FP` gives the paths of the bold and the regular face."""
import os

_CANDIDATES = [
    # (bold, regular)
    (r"C:\Windows\Fonts\segoeuib.ttf", r"C:\Windows\Fonts\segoeui.ttf"),
    ("/System/Library/Fonts/Supplemental/Arial Bold.ttf", "/System/Library/Fonts/Supplemental/Arial.ttf"),
    ("/Library/Fonts/Arial Bold.ttf", "/Library/Fonts/Arial.ttf"),
    ("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"),
    ("/usr/share/fonts/dejavu/DejaVuSans-Bold.ttf", "/usr/share/fonts/dejavu/DejaVuSans.ttf"),
]


def _find():
    env = os.environ.get("FILM_FONT_BOLD"), os.environ.get("FILM_FONT")
    if env[0] and env[1]:
        return env
    for bold, regular in _CANDIDATES:
        if os.path.exists(bold) and os.path.exists(regular):
            return bold, regular
    raise SystemExit("No font found: set FILM_FONT_BOLD and FILM_FONT to .ttf files that draw IPA (for example DejaVu Sans).")


FB, FP = _find()
