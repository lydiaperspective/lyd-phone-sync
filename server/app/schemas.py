from datetime import datetime
from pydantic import BaseModel, ConfigDict, Field

class AccountCredentials(BaseModel):
    email: str = Field(min_length=3, max_length=254)
    password: str = Field(min_length=12, max_length=256)

class AccountResponse(BaseModel):
    account_token: str
    email: str

class EnrollRequest(BaseModel):
    enrollment_token: str = Field(min_length=24, max_length=512)
    device_name: str = Field(min_length=1, max_length=120)
    model: str = Field(default="Unknown Android device", max_length=120)
    android_version: str = Field(default="Unknown", max_length=40)

class AccountEnrollRequest(BaseModel):
    device_name: str = Field(min_length=1, max_length=120)
    model: str = Field(default="Unknown Android device", max_length=120)
    android_version: str = Field(default="Unknown", max_length=40)

class EnrollResponse(BaseModel):
    device_id: str
    device_token: str

class ProfileCreate(BaseModel):
    name: str = Field(min_length=1, max_length=120)

class ProfileResponse(BaseModel):
    model_config = ConfigDict(from_attributes=True)
    id: str
    name: str
    created_at: datetime

class BackupResponse(BaseModel):
    model_config = ConfigDict(from_attributes=True)
    id: str
    category: str
    version: int
    size_bytes: int
    sha256: str
    created_at: datetime
