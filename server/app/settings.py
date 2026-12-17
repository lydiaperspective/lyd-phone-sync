from pydantic_settings import BaseSettings, SettingsConfigDict

class Settings(BaseSettings):
    database_url: str
    enrollment_token: str
    backup_root: str = "/data/backups"
    max_backup_bytes: int = 50 * 1024 * 1024
    model_config = SettingsConfigDict(case_sensitive=False)

settings = Settings()
