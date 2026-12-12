"""Les tests se lancent depuis backend/ (python -m pytest) ou depuis la racine du dépôt (pytest backend)."""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
