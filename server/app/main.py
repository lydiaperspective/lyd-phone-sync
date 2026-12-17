import hashlib
import uuid
import shutil
from datetime import datetime, timezone
from pathlib import Path
from fastapi import Depends, FastAPI, Header, HTTPException, Request
from fastapi.responses import FileResponse, HTMLResponse, Response
from fastapi.staticfiles import StaticFiles
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Session
from .db import get_db
from .models import Backup, Device, Profile, User
from .schemas import AccountCredentials, AccountEnrollRequest, AccountResponse, BackupResponse, EnrollRequest, EnrollResponse, ProfileCreate, ProfileResponse
from .security import constant_time_equal, new_account_token, new_device_token, password_hash, require_account, require_device, token_hash, verify_password
from .settings import settings
app = FastAPI(title="Lyd Phone Sync API", version="0.2.0")
app.mount("/static", StaticFiles(directory=str(Path(__file__).parent / "static")), name="static")

@app.middleware("http")
async def security_headers(request: Request, call_next):
    response = await call_next(request)
    response.headers["Content-Security-Policy"] = "default-src 'self'; script-src 'self'; style-src 'self'; connect-src 'self'; img-src 'self' data:; object-src 'none'; base-uri 'none'; frame-ancestors 'none'"
    response.headers["X-Content-Type-Options"] = "nosniff"
    response.headers["X-Frame-Options"] = "DENY"
    response.headers["Referrer-Policy"] = "no-referrer"
    if request.url.path.startswith("/api/") or request.url.path == "/dashboard" or request.url.path.startswith("/static/"):
        response.headers["Cache-Control"] = "no-store"
    return response

@app.get("/dashboard", response_class=HTMLResponse)
def dashboard():
    return FileResponse(Path(__file__).parent / "static" / "index.html", media_type="text/html")


@app.get("/health")
def health():
    return {"status": "ok", "service": "lyd-phone-sync"}

def issue_account_session(user: User, db: Session) -> AccountResponse:
    token = new_account_token()
    user.account_token_hash = token_hash(token)
    db.commit()
    return AccountResponse(account_token=token, email=user.email)

@app.post("/api/v1/account/register", response_model=AccountResponse)
def register_account(payload: AccountCredentials, db: Session = Depends(get_db)):
    email = payload.email.strip().lower()
    if "@" not in email or email.startswith("@") or email.endswith("@"):
        raise HTTPException(status_code=422, detail="Enter a valid email address")
    user = User(email=email, password_hash=password_hash(payload.password))
    db.add(user)
    try:
        db.commit()
        db.refresh(user)
    except IntegrityError:
        db.rollback()
        raise HTTPException(status_code=409, detail="That email is already registered. Switch to Log in or use a different email address.")
    return issue_account_session(user, db)

@app.post("/api/v1/account/login", response_model=AccountResponse)
def login_account(payload: AccountCredentials, db: Session = Depends(get_db)):
    email = payload.email.strip().lower()
    user = db.query(User).filter(User.email == email).first()
    if user is None or not verify_password(payload.password, user.password_hash):
        raise HTTPException(status_code=401, detail="Email or password is incorrect")
    return issue_account_session(user, db)

@app.post("/api/v1/account/logout", status_code=204)
def logout_account(user: User = Depends(require_account), db: Session = Depends(get_db)):
    user.account_token_hash = None
    db.commit()
    return Response(status_code=204)

@app.post("/api/v1/devices/enroll-account", response_model=EnrollResponse)
def enroll_account_device(payload: AccountEnrollRequest, user: User = Depends(require_account), db: Session = Depends(get_db)):
    name = payload.device_name.strip()
    if not name:
        raise HTTPException(status_code=422, detail="Device name cannot be blank")
    token = new_device_token()
    device = Device(user_id=user.id, display_name=name, model=payload.model,
                    android_version=payload.android_version, token_hash=token_hash(token))
    db.add(device)
    db.commit()
    db.refresh(device)
    return EnrollResponse(device_id=device.id, device_token=token)

@app.post("/api/v1/devices/enroll", response_model=EnrollResponse)
def enroll(payload: EnrollRequest, db: Session = Depends(get_db)):
    if not constant_time_equal(payload.enrollment_token, settings.enrollment_token):
        raise HTTPException(status_code=401, detail="Invalid enrollment token")
    token = new_device_token()
    device = Device(display_name=payload.device_name.strip(), model=payload.model,
                    android_version=payload.android_version, token_hash=token_hash(token))
    if not device.display_name:
        raise HTTPException(status_code=422, detail="Device name cannot be blank")
    db.add(device)
    db.commit()
    db.refresh(device)
    return EnrollResponse(device_id=device.id, device_token=token)

@app.delete("/api/v1/devices/me", status_code=204)
def revoke_current_device(device: Device = Depends(require_device), db: Session = Depends(get_db)):
    device.revoked_at = datetime.now(timezone.utc)
    db.commit()
    return Response(status_code=204)

@app.get("/api/v1/account/profiles")
def list_account_profiles(user: User = Depends(require_account), db: Session = Depends(get_db)):
    """List every profile on devices enrolled to this account, including revoked devices."""
    rows = (
        db.query(Profile, Device)
        .join(Device, Profile.device_id == Device.id)
        .filter(Device.user_id == user.id)
        .order_by(Profile.created_at.desc())
        .all()
    )
    return [
        {
            "id": profile.id,
            "name": profile.name,
            "created_at": profile.created_at,
            "device_id": device.id,
            "device_name": device.display_name,
            "device_revoked": device.revoked_at is not None,
        }
        for profile, device in rows
    ]

def owned_account_profile(profile_id: str, user: User, db: Session) -> Profile:
    row = (
        db.query(Profile)
        .join(Device, Profile.device_id == Device.id)
        .filter(Profile.id == profile_id, Device.user_id == user.id)
        .first()
    )
    if row is None:
        raise HTTPException(status_code=404, detail="Profile not found")
    return row

@app.get("/api/v1/account/profiles/{profile_id}/backups", response_model=list[BackupResponse])
def list_account_backups(profile_id: str, user: User = Depends(require_account), db: Session = Depends(get_db)):
    profile = owned_account_profile(profile_id, user, db)
    return db.query(Backup).filter(Backup.profile_id == profile.id).order_by(Backup.created_at.desc()).all()

@app.get("/api/v1/account/profiles/{profile_id}/backups/{category}/{version}")
def download_account_backup(profile_id: str, category: str, version: int,
                            user: User = Depends(require_account), db: Session = Depends(get_db)):
    profile = owned_account_profile(profile_id, user, db)
    validate_category(category)
    record = db.query(Backup).filter(
        Backup.profile_id == profile.id,
        Backup.category == category,
        Backup.version == version,
    ).first()
    if record is None or not Path(record.object_path).is_file():
        raise HTTPException(status_code=404, detail="Backup not found")
    return FileResponse(
        record.object_path,
        media_type="application/octet-stream",
        filename=f"{category}-{record.version}.blob",
        headers={"X-Backup-Version": str(record.version), "X-Backup-SHA256": record.sha256},
    )

@app.get("/api/v1/profiles", response_model=list[ProfileResponse])
def list_profiles(device: Device = Depends(require_device), db: Session = Depends(get_db)):
    return db.query(Profile).filter(Profile.device_id == device.id).order_by(Profile.created_at.desc()).all()

@app.post("/api/v1/profiles", response_model=ProfileResponse)
def create_profile(payload: ProfileCreate, device: Device = Depends(require_device), db: Session = Depends(get_db)):
    name = payload.name.strip()
    if not name:
        raise HTTPException(status_code=422, detail="Profile name cannot be blank")
    profile = Profile(device_id=device.id, name=name)
    db.add(profile)
    db.commit()
    db.refresh(profile)
    return profile

@app.delete("/api/v1/profiles/{profile_id}", status_code=204)
def delete_profile(profile_id: str, device: Device = Depends(require_device), db: Session = Depends(get_db)):
    profile = owned_profile(profile_id, device, db)
    backup_paths = [Path(item.object_path) for item in db.query(Backup).filter(Backup.profile_id == profile.id).all()]
    profile_dir = Path(settings.backup_root) / profile.id
    db.delete(profile)
    db.commit()
    for path in backup_paths:
        path.unlink(missing_ok=True)
    shutil.rmtree(profile_dir, ignore_errors=True)
    return Response(status_code=204)

def owned_profile(profile_id: str, device: Device, db: Session) -> Profile:
    profile = db.query(Profile).filter(Profile.id == profile_id, Profile.device_id == device.id).first()
    if profile is None:
        raise HTTPException(status_code=404, detail="Profile not found")
    return profile

def validate_category(category: str):
    if not category or len(category) > 64 or not category.replace("-", "").replace("_", "").isalnum():
        raise HTTPException(status_code=400, detail="Invalid backup category")

@app.get("/api/v1/profiles/{profile_id}/backups", response_model=list[BackupResponse])
def list_backups(profile_id: str, device: Device = Depends(require_device), db: Session = Depends(get_db)):
    profile = owned_profile(profile_id, device, db)
    return db.query(Backup).filter(Backup.profile_id == profile.id).order_by(Backup.created_at.desc()).all()

@app.put("/api/v1/profiles/{profile_id}/backups/{category}", response_model=BackupResponse)
async def upload_backup(profile_id: str, category: str, request: Request,
                        device: Device = Depends(require_device), db: Session = Depends(get_db),
                        x_backup_version: int = Header(default=1, alias="X-Backup-Version")):
    profile = owned_profile(profile_id, device, db)
    validate_category(category)
    if x_backup_version < 1:
        raise HTTPException(status_code=400, detail="Backup version must be positive")
    chunks = []
    total = 0
    async for chunk in request.stream():
        total += len(chunk)
        if total > settings.max_backup_bytes:
            raise HTTPException(status_code=413, detail="Backup payload exceeds configured size limit")
        chunks.append(chunk)
    body = b"".join(chunks)
    if not body:
        raise HTTPException(status_code=400, detail="Backup payload cannot be empty")
    digest = hashlib.sha256(body).hexdigest()
    object_id = str(uuid.uuid4())
    folder = Path(settings.backup_root) / profile.id / category
    folder.mkdir(parents=True, exist_ok=True)
    object_path = folder / f"{x_backup_version}-{object_id}.blob"
    object_path.write_bytes(body)
    record = Backup(profile_id=profile.id, category=category, version=x_backup_version,
                    object_path=str(object_path), size_bytes=len(body), sha256=digest)
    try:
        db.add(record)
        db.commit()
        db.refresh(record)
    except Exception:
        db.rollback()
        object_path.unlink(missing_ok=True)
        raise HTTPException(status_code=409, detail="That backup version already exists")
    retention = settings.backup_versions_to_keep
    older = db.query(Backup).filter(
        Backup.profile_id == profile.id,
        Backup.category == category,
    ).order_by(Backup.version.desc()).offset(retention).all()
    removed_paths = [Path(item.object_path) for item in older]
    for item in older:
        db.delete(item)
    if older:
        db.commit()
        for old_path in removed_paths:
            old_path.unlink(missing_ok=True)
    return record

@app.get("/api/v1/profiles/{profile_id}/backups/{category}")
def download_backup(profile_id: str, category: str, device: Device = Depends(require_device), db: Session = Depends(get_db)):
    profile = owned_profile(profile_id, device, db)
    validate_category(category)
    record = db.query(Backup).filter(Backup.profile_id == profile.id, Backup.category == category).order_by(Backup.version.desc()).first()
    if record is None or not Path(record.object_path).is_file():
        raise HTTPException(status_code=404, detail="Backup not found")
    return FileResponse(record.object_path, media_type="application/octet-stream", filename=f"{category}-{record.version}.blob",
                        headers={"X-Backup-Version": str(record.version), "X-Backup-SHA256": record.sha256})
