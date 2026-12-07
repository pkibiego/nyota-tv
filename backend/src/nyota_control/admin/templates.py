from pathlib import Path

from fastapi.templating import Jinja2Templates

_TEMPLATE_DIR = Path(__file__).resolve().parents[1] / "templates"
templates = Jinja2Templates(directory=str(_TEMPLATE_DIR))


def _dt(value):
    return value.strftime("%Y-%m-%d %H:%M") if value else "—"


templates.env.filters["dt"] = _dt
