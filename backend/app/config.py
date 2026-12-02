from pydantic_settings import BaseSettings, SettingsConfigDict
class Settings(BaseSettings):
    DATABASE_URL: str = "sqlite:///./swolo_dev.db"
    SECRET_KEY: str = "dev-only-change-me"
    ALGORITHM: str = "HS256"
    ACCESS_TOKEN_EXPIRE_MINUTES: int = 60
    REFRESH_TOKEN_EXPIRE_DAYS: int = 30
    MEDIA_DIR: str = "./uploads"
    APP_ENV: str = "development"
    CORS_ORIGINS: str = "http://localhost:8000,http://localhost:3000"
    APPLE_CLIENT_ID: str = ""
    GOOGLE_CLIENT_ID: str = ""
    STRIPE_SECRET_KEY: str = ""
    S3_BUCKET: str = ""
    model_config = SettingsConfigDict(env_file=".env", extra="ignore")
settings = Settings()
