import sys
from pathlib import Path

BASE_DIR = Path(__file__).resolve().parent
if str(BASE_DIR) not in sys.path:
    sys.path.insert(0, str(BASE_DIR))

from kasirku_reports.env_and_session import load_dotenv_file  # noqa: E402

load_dotenv_file(BASE_DIR / ".env")

from app import app as application  # noqa: E402,F401
