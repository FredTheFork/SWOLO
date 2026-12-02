from datetime import datetime
from typing import Literal
from pydantic import BaseModel, EmailStr, Field, field_validator
import re
class Register(BaseModel):
    email: EmailStr
    username: str = Field(min_length=3, max_length=30)
    display_name: str = Field(min_length=1, max_length=100)
    password: str = Field(min_length=10, max_length=128)
    @field_validator('username')
    @classmethod
    def username_valid(cls, v):
        v = v.lower()
        if not re.fullmatch(r'[a-z0-9_]+', v): raise ValueError('Use letters, digits and underscores')
        return v
class Login(BaseModel):
    email: EmailStr
    password: str = Field(max_length=128)
class ProfileUpdate(BaseModel):
    display_name: str = Field(min_length=1, max_length=100)
    bio: str = Field(default='', max_length=1000)
    location_general: str = Field(default='', max_length=100)
    is_private: bool = False
    show_location: bool | None = None
    restrict_discovery: bool | None = None
class ClubCreate(BaseModel):
    name: str = Field(min_length=1, max_length=200)
    username: str = Field(min_length=3, max_length=50, pattern=r'^[a-z0-9_]+$')
    description: str = Field(default='', max_length=3000)
    location_general: str = Field(default='', max_length=100)
    join_mode: Literal['open', 'approval'] = 'open'
    is_private: bool = False
    activity_categories: list[str] = Field(default_factory=list, max_length=20)
class EventCreate(BaseModel):
    title: str = Field(min_length=1, max_length=200)
    description: str = Field(default='', max_length=3000)
    activity_category: str = Field(default='', max_length=50)
    location_general: str = Field(default='', max_length=200)
    starts_at: datetime
    duration_minutes: int = Field(default=60, ge=1, le=1440)
    max_attendance: int | None = Field(default=None, ge=1, le=10000)
    club_id: str | None = None
    visibility: Literal['public', 'club_only'] = 'public'
class PostCreate(BaseModel):
    content: str = Field(min_length=1, max_length=3000)
    post_type: Literal['general', 'achievement', 'training_moment', 'technique'] = 'general'
    visibility: Literal['public', 'followers', 'club'] = 'public'
    club_id: str | None = None
    @field_validator('content')
    @classmethod
    def no_nul(cls, value):
        if '\x00' in value: raise ValueError('NUL characters are not allowed')
        return value
class CommentCreate(BaseModel):
    content: str = Field(min_length=1, max_length=1000)
class ReportCreate(BaseModel):
    target_type: Literal['post','comment','profile','club','event']
    target_id: str = Field(min_length=1, max_length=36)
    category: str = Field(min_length=1, max_length=50)
    details: str = Field(default='', max_length=2000)
class DeleteAccount(BaseModel):
    password: str = Field(min_length=1, max_length=128)
    confirmation: Literal['DELETE']
class ClubTransferCreate(BaseModel):
    candidate_id: str = Field(min_length=1, max_length=36)

class RegistrationView(BaseModel):
    event_id: str
    status: Literal['confirmed', 'waitlisted']
    title: str
    starts_at: str | None
    details_available: bool
