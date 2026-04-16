"""
WSGI entry for production (Gunicorn).
Usage: gunicorn -w 2 -b 0.0.0.0:5000 --timeout 120 wsgi:app
"""
from app import app, preload_model

preload_model()
