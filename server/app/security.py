import hashlib
import hmac
import secrets
from fastapi import Depends, Header, HTTPException
from sqlalchemy.orm import Session
from .db import get_db
from .models import Device

def token_hash(token: str) -> str:
    return hashlib.sha256(token.encode("utf-8")).hexdigest()

def new_device_token() -> str:
    return secrets.token_urlsafe(48)

def constant_time_equal(a: str, b: str) -> bool:
    return hmac.compare_digest(a, b)

def require_device(authorization: str | None = Header(default=None), db: Session = Depends(get_db)) -> Device:
    if not authorization or not authorization.startswith("Bearer "):
        raise HTTPException(status_code=401, detail="Bearer device token required")
    raw = authorization.removeprefix("Bearer ").strip()
    if not raw or len(raw) > 512:
        raise HTTPException(status_code=401, detail="Invalid device token")
    device = db.query(Device).filter(Device.token_hash == token_hash(raw), Device.revoked_at.is_(None)).first()
    if device is None:
        raise HTTPException(status_code=401, detail="Invalid or revoked device token")
    return device
