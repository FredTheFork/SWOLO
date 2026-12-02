import uuid, datetime
from sqlalchemy import Column, String, Text, Integer, Float, Boolean, DateTime, ForeignKey, Enum, UniqueConstraint, Index
from sqlalchemy.orm import relationship
from sqlalchemy.dialects.postgresql import JSONB
from sqlalchemy import JSON, text
from .database import Base

def uid(): return str(uuid.uuid4())
def now(): return datetime.datetime.utcnow()

class User(Base):
    __tablename__ = "users"
    id = Column(String(36), primary_key=True, default=uid)
    email = Column(String(255), unique=True, index=True, nullable=False)
    username = Column(String(50), unique=True, index=True, nullable=False)
    hashed_password = Column(String(255), nullable=True)
    display_name = Column(String(100), nullable=False, default="")
    bio = Column(Text, default="")
    avatar_url = Column(String(500), default="")
    cover_url = Column(String(500), default="")
    location_general = Column(String(100), default="")
    latitude = Column(Float, nullable=True)
    longitude = Column(Float, nullable=True)
    account_type = Column(String(20), default="member")  # member, professional, gym, club_owner
    is_private = Column(Boolean, default=False)
    is_verified_email = Column(Boolean, default=False)
    is_suspended = Column(Boolean, default=False)
    is_staff = Column(Boolean, default=False)
    staff_role = Column(String(30), default="")  # moderator, admin, support
    created_at = Column(DateTime, default=now)
    updated_at = Column(DateTime, default=now, onupdate=now)
    deleted_at = Column(DateTime, nullable=True)
    # relationships
    profile = relationship("UserProfile", uselist=False, cascade="all, delete-orphan")
    preferences = relationship("UserPreferences", uselist=False, cascade="all, delete-orphan")
    posts = relationship("Post", back_populates="author", cascade="all, delete-orphan")

class UserProfile(Base):
    __tablename__ = "user_profiles"
    id = Column(String(36), primary_key=True, default=uid)
    user_id = Column(String(36), ForeignKey("users.id", ondelete="CASCADE"), unique=True, nullable=False)
    home_gym = Column(String(200), default="")
    preferred_activities = Column(JSON, default=list)
    interests = Column(JSON, default=list)
    allow_mentions = Column(Boolean, default=True)
    allow_messages_from = Column(String(20), default="everyone")  # everyone, friends, none
    restrict_discovery = Column(Boolean, default=False)
    show_home_gym = Column(Boolean, default=False)
    show_location = Column(Boolean, default=False)

class UserPreferences(Base):
    __tablename__ = "user_preferences"
    id = Column(String(36), primary_key=True, default=uid)
    user_id = Column(String(36), ForeignKey("users.id", ondelete="CASCADE"), unique=True, nullable=False)
    feed_mode = Column(String(20), default="following")  # following, chronological, discover
    push_social = Column(Boolean, default=True)
    push_clubs = Column(Boolean, default=True)
    push_events = Column(Boolean, default=True)
    push_messages = Column(Boolean, default=True)
    push_achievements = Column(Boolean, default=True)
    push_checkins = Column(Boolean, default=False)
    email_notifications = Column(Boolean, default=True)
    checkin_prompt_enabled = Column(Boolean, default=False)
    checkin_prompt_days = Column(JSON, default=["mon","tue","wed","thu","fri","sat","sun"])
    checkin_prompt_time = Column(String(10), default="12:00")

class ActivityCategory(Base):
    __tablename__ = "activity_categories"
    id = Column(String(36), primary_key=True, default=uid)
    slug = Column(String(50), unique=True, nullable=False)
    name = Column(String(100), nullable=False)
    icon = Column(String(50), default="")

class FollowRelationship(Base):
    __tablename__ = "follow_relationships"
    id = Column(String(36), primary_key=True, default=uid)
    follower_id = Column(String(36), ForeignKey("users.id", ondelete="CASCADE"), nullable=False)
    following_id = Column(String(36), ForeignKey("users.id", ondelete="CASCADE"), nullable=False)
    status = Column(String(20), default="accepted")  # pending, accepted
    created_at = Column(DateTime, default=now)
    __table_args__ = (UniqueConstraint("follower_id","following_id"), Index("ix_follow_following","following_id"))

class Friendship(Base):
    __tablename__ = "friendships"
    id = Column(String(36), primary_key=True, default=uid)
    user_a = Column(String(36), ForeignKey("users.id", ondelete="CASCADE"), nullable=False)
    user_b = Column(String(36), ForeignKey("users.id", ondelete="CASCADE"), nullable=False)
    status = Column(String(20), default="pending")  # pending, accepted, declined
    requested_by = Column(String(36), ForeignKey("users.id"), nullable=False)
    created_at = Column(DateTime, default=now)
    __table_args__ = (UniqueConstraint("user_a","user_b"),)

class Block(Base):
    __tablename__ = "blocks"
    id = Column(String(36), primary_key=True, default=uid)
    blocker_id = Column(String(36), ForeignKey("users.id", ondelete="CASCADE"), nullable=False)
    blocked_id = Column(String(36), ForeignKey("users.id", ondelete="CASCADE"), nullable=False)
    created_at = Column(DateTime, default=now)
    __table_args__ = (UniqueConstraint("blocker_id","blocked_id"),)

class Mute(Base):
    __tablename__ = "mutes"
    id = Column(String(36), primary_key=True, default=uid)
    muter_id = Column(String(36), ForeignKey("users.id", ondelete="CASCADE"), nullable=False)
    muted_id = Column(String(36), ForeignKey("users.id", ondelete="CASCADE"), nullable=False)
    __table_args__ = (UniqueConstraint("muter_id","muted_id"),)

class Gym(Base):
    __tablename__ = "gyms"
    id = Column(String(36), primary_key=True, default=uid)
    name = Column(String(200), nullable=False)
    address_general = Column(String(300), default="")
    postcode_area = Column(String(20), default="")
    town = Column(String(100), default="")
    city = Column(String(100), default="")
    latitude = Column(Float, nullable=True)
    longitude = Column(Float, nullable=True)
    owner_user_id = Column(String(36), ForeignKey("users.id"), nullable=True)
    description = Column(Text, default="")
    created_at = Column(DateTime, default=now)

class Venue(Base):
    __tablename__ = "venues"
    id = Column(String(36), primary_key=True, default=uid)
    name = Column(String(200), nullable=False)
    address_general = Column(String(300), default="")
    postcode_area = Column(String(20), default="")
    latitude = Column(Float, nullable=True)
    longitude = Column(Float, nullable=True)
    venue_type = Column(String(50), default="gym")

class Club(Base):
    __tablename__ = "clubs"
    id = Column(String(36), primary_key=True, default=uid)
    name = Column(String(200), nullable=False)
    username = Column(String(50), unique=True, index=True, nullable=False)
    description = Column(Text, default="")
    image_url = Column(String(500), default="")
    cover_url = Column(String(500), default="")
    location_general = Column(String(100), default="")
    postcode_area = Column(String(20), default="")
    latitude = Column(Float, nullable=True)
    longitude = Column(Float, nullable=True)
    venue_id = Column(String(36), ForeignKey("venues.id"), nullable=True)
    owner_id = Column(String(36), ForeignKey("users.id"), nullable=False)
    is_private = Column(Boolean, default=False)
    join_mode = Column(String(20), default="open")  # open, approval, invite_only
    invite_code = Column(String(50), default="")
    membership_rules = Column(Text, default="")
    activity_categories = Column(JSON, default=list)
    founded_at = Column(DateTime, default=now)
    created_at = Column(DateTime, default=now)
    deleted_at = Column(DateTime, nullable=True)
    memberships = relationship("ClubMembership", cascade="all, delete-orphan")

class ClubMembership(Base):
    __tablename__ = "club_memberships"
    id = Column(String(36), primary_key=True, default=uid)
    club_id = Column(String(36), ForeignKey("clubs.id", ondelete="CASCADE"), nullable=False)
    user_id = Column(String(36), ForeignKey("users.id", ondelete="CASCADE"), nullable=False)
    role = Column(String(20), default="member")  # owner, admin, moderator, organiser, member
    status = Column(String(20), default="active")  # pending, active, suspended, removed
    joined_at = Column(DateTime, default=now)
    __table_args__ = (UniqueConstraint("club_id","user_id"), Index("ix_club_member_user","user_id"))

class ClubInvitation(Base):
    __tablename__ = "club_invitations"
    id = Column(String(36), primary_key=True, default=uid)
    club_id = Column(String(36), ForeignKey("clubs.id", ondelete="CASCADE"), nullable=False)
    invited_by = Column(String(36), ForeignKey("users.id"), nullable=False)
    invited_user_id = Column(String(36), ForeignKey("users.id"), nullable=True)
    invite_code = Column(String(50), default="")
    status = Column(String(20), default="pending")
    created_at = Column(DateTime, default=now)

class Event(Base):
    __tablename__ = "events"
    id = Column(String(36), primary_key=True, default=uid)
    title = Column(String(300), nullable=False)
    description = Column(Text, default="")
    activity_category = Column(String(50), default="")
    cover_url = Column(String(500), default="")
    organiser_id = Column(String(36), ForeignKey("users.id"), nullable=False)
    club_id = Column(String(36), ForeignKey("clubs.id"), nullable=True)
    venue_id = Column(String(36), ForeignKey("venues.id"), nullable=True)
    location_general = Column(String(200), default="")
    meeting_point = Column(String(300), default="")
    latitude = Column(Float, nullable=True)
    longitude = Column(Float, nullable=True)
    starts_at = Column(DateTime, nullable=False)
    duration_minutes = Column(Integer, default=60)
    max_attendance = Column(Integer, nullable=True)
    registration_deadline = Column(DateTime, nullable=True)
    price_pence = Column(Integer, default=0)
    currency = Column(String(10), default="GBP")
    age_restriction = Column(String(20), default="")
    equipment = Column(Text, default="")
    accessibility_info = Column(Text, default="")
    cancellation_policy = Column(Text, default="")
    visibility = Column(String(20), default="public")  # public, private, club_only, invite_only
    event_type = Column(String(30), default="group_session")
    is_recurring = Column(Boolean, default=False)
    recurrence_rule = Column(String(200), default="")
    series_id = Column(String(36), nullable=True, index=True)
    is_cancelled = Column(Boolean, default=False)
    created_at = Column(DateTime, default=now)
    deleted_at = Column(DateTime, nullable=True)

class Registration(Base):
    __tablename__ = "registrations"
    id = Column(String(36), primary_key=True, default=uid)
    event_id = Column(String(36), ForeignKey("events.id", ondelete="CASCADE"), nullable=False)
    user_id = Column(String(36), ForeignKey("users.id", ondelete="CASCADE"), nullable=False)
    status = Column(String(20), default="confirmed")  # confirmed, waitlisted, cancelled, pending
    created_at = Column(DateTime, default=now)
    __table_args__ = (UniqueConstraint("event_id","user_id"), Index("ix_reg_event","event_id"))

class AttendanceRecord(Base):
    __tablename__ = "attendance_records"
    id = Column(String(36), primary_key=True, default=uid)
    event_id = Column(String(36), ForeignKey("events.id", ondelete="CASCADE"), nullable=False)
    user_id = Column(String(36), ForeignKey("users.id", ondelete="CASCADE"), nullable=False)
    method = Column(String(30), default="organiser")  # organiser, qr, code, location
    confirmed_at = Column(DateTime, default=now)
    __table_args__ = (UniqueConstraint("event_id","user_id"),)

class Post(Base):
    __tablename__ = "posts"
    id = Column(String(36), primary_key=True, default=uid)
    author_id = Column(String(36), ForeignKey("users.id", ondelete="CASCADE"), nullable=False)
    club_id = Column(String(36), ForeignKey("clubs.id"), nullable=True)
    event_id = Column(String(36), ForeignKey("events.id"), nullable=True)
    post_type = Column(String(30), default="general")  # general, achievement, training_moment, technique, event, professional
    content = Column(Text, default="")
    visibility = Column(String(20), default="public")  # public, followers, friends, club, private
    is_pinned = Column(Boolean, default=False)
    is_announcement = Column(Boolean, default=False)
    location_tag = Column(String(100), default="")
    created_at = Column(DateTime, default=now)
    updated_at = Column(DateTime, default=now, onupdate=now)
    deleted_at = Column(DateTime, nullable=True)
    author = relationship("User", back_populates="posts")
    media = relationship("PostMedia", cascade="all, delete-orphan")

class PostMedia(Base):
    __tablename__ = "post_media"
    id = Column(String(36), primary_key=True, default=uid)
    post_id = Column(String(36), ForeignKey("posts.id", ondelete="CASCADE"), nullable=False)
    media_type = Column(String(20), default="photo")  # photo, video
    url = Column(String(500), nullable=False)
    thumbnail_url = Column(String(500), default="")
    width = Column(Integer, default=0)
    height = Column(Integer, default=0)
    sort_order = Column(Integer, default=0)
    moderation_status = Column(String(20), default="pending")

class Comment(Base):
    __tablename__ = "comments"
    id = Column(String(36), primary_key=True, default=uid)
    post_id = Column(String(36), ForeignKey("posts.id", ondelete="CASCADE"), nullable=False)
    author_id = Column(String(36), ForeignKey("users.id", ondelete="CASCADE"), nullable=False)
    parent_id = Column(String(36), ForeignKey("comments.id"), nullable=True)
    content = Column(Text, nullable=False)
    is_pinned = Column(Boolean, default=False)
    created_at = Column(DateTime, default=now)
    deleted_at = Column(DateTime, nullable=True)

class PostReaction(Base):
    __tablename__ = "post_reactions"
    id = Column(String(36), primary_key=True, default=uid)
    post_id = Column(String(36), ForeignKey("posts.id", ondelete="CASCADE"), nullable=False)
    user_id = Column(String(36), ForeignKey("users.id", ondelete="CASCADE"), nullable=False)
    reaction = Column(String(30), default="like")
    created_at = Column(DateTime, default=now)
    __table_args__ = (UniqueConstraint("post_id","user_id","reaction"),)

class CommentReaction(Base):
    __tablename__ = "comment_reactions"
    id = Column(String(36), primary_key=True, default=uid)
    comment_id = Column(String(36), ForeignKey("comments.id", ondelete="CASCADE"), nullable=False)
    user_id = Column(String(36), ForeignKey("users.id", ondelete="CASCADE"), nullable=False)
    reaction = Column(String(30), default="like")
    __table_args__ = (UniqueConstraint("comment_id","user_id","reaction"),)

class Mention(Base):
    __tablename__ = "mentions"
    id = Column(String(36), primary_key=True, default=uid)
    post_id = Column(String(36), ForeignKey("posts.id", ondelete="CASCADE"), nullable=True)
    comment_id = Column(String(36), ForeignKey("comments.id", ondelete="CASCADE"), nullable=True)
    mentioned_user_id = Column(String(36), ForeignKey("users.id", ondelete="CASCADE"), nullable=False)
    created_at = Column(DateTime, default=now)

class SavedPost(Base):
    __tablename__ = "saved_posts"
    id = Column(String(36), primary_key=True, default=uid)
    post_id = Column(String(36), ForeignKey("posts.id", ondelete="CASCADE"), nullable=False)
    user_id = Column(String(36), ForeignKey("users.id", ondelete="CASCADE"), nullable=False)
    created_at = Column(DateTime, default=now)
    __table_args__ = (UniqueConstraint("post_id","user_id"),)

class Hashtag(Base):
    __tablename__ = "hashtags"
    id = Column(String(36), primary_key=True, default=uid)
    tag = Column(String(100), unique=True, nullable=False)

class PostHashtag(Base):
    __tablename__ = "post_hashtags"
    post_id = Column(String(36), ForeignKey("posts.id", ondelete="CASCADE"), primary_key=True)
    hashtag_id = Column(String(36), ForeignKey("hashtags.id", ondelete="CASCADE"), primary_key=True)

class CheckInPrompt(Base):
    __tablename__ = "checkin_prompts"
    id = Column(String(36), primary_key=True, default=uid)
    user_id = Column(String(36), ForeignKey("users.id", ondelete="CASCADE"), nullable=False)
    prompt_date = Column(String(10), nullable=False)
    prompt_time = Column(String(10), default="12:00")
    window_ends_at = Column(DateTime, nullable=True)
    sent_at = Column(DateTime, default=now)

class CheckIn(Base):
    __tablename__ = "checkins"
    id = Column(String(36), primary_key=True, default=uid)
    user_id = Column(String(36), ForeignKey("users.id", ondelete="CASCADE"), nullable=False)
    photo_url = Column(String(500), nullable=False)
    caption = Column(Text, default="")
    audience = Column(String(20), default="friends")  # friends, club, public
    club_id = Column(String(36), ForeignKey("clubs.id"), nullable=True)
    venue_id = Column(String(36), ForeignKey("venues.id"), nullable=True)
    event_id = Column(String(36), ForeignKey("events.id"), nullable=True)
    verification_method = Column(String(30), default="none")  # none, qr, code, geofence, organiser
    created_at = Column(DateTime, default=now)

class Conversation(Base):
    __tablename__ = "conversations"
    id = Column(String(36), primary_key=True, default=uid)
    conv_type = Column(String(20), default="direct")  # direct, group, club, event
    title = Column(String(200), default="")
    club_id = Column(String(36), ForeignKey("clubs.id"), nullable=True)
    event_id = Column(String(36), ForeignKey("events.id"), nullable=True)
    created_by = Column(String(36), ForeignKey("users.id"), nullable=False)
    created_at = Column(DateTime, default=now)
    members = relationship("ConversationMember", cascade="all, delete-orphan")

class ConversationMember(Base):
    __tablename__ = "conversation_members"
    id = Column(String(36), primary_key=True, default=uid)
    conversation_id = Column(String(36), ForeignKey("conversations.id", ondelete="CASCADE"), nullable=False)
    user_id = Column(String(36), ForeignKey("users.id", ondelete="CASCADE"), nullable=False)
    role = Column(String(20), default="member")
    last_read_at = Column(DateTime, nullable=True)
    __table_args__ = (UniqueConstraint("conversation_id","user_id"),)

class Message(Base):
    __tablename__ = "messages"
    id = Column(String(36), primary_key=True, default=uid)
    conversation_id = Column(String(36), ForeignKey("conversations.id", ondelete="CASCADE"), nullable=False)
    sender_id = Column(String(36), ForeignKey("users.id", ondelete="CASCADE"), nullable=False)
    content = Column(Text, default="")
    media_url = Column(String(500), default="")
    idempotency_key = Column(String(100), unique=True, nullable=True)
    is_announcement = Column(Boolean, default=False)
    created_at = Column(DateTime, default=now)
    deleted_at = Column(DateTime, nullable=True)

class Notification(Base):
    __tablename__ = "notifications"
    id = Column(String(36), primary_key=True, default=uid)
    user_id = Column(String(36), ForeignKey("users.id", ondelete="CASCADE"), nullable=False)
    notif_type = Column(String(40), nullable=False)
    title = Column(String(200), default="")
    body = Column(Text, default="")
    related_id = Column(String(36), default="")
    is_read = Column(Boolean, default=False)
    created_at = Column(DateTime, default=now)

class AchievementDefinition(Base):
    __tablename__ = "achievement_definitions"
    id = Column(String(36), primary_key=True, default=uid)
    slug = Column(String(80), unique=True, nullable=False)
    name = Column(String(150), nullable=False)
    description = Column(Text, default="")
    category = Column(String(40), default="participation")
    icon = Column(String(50), default="trophy")

class UserAchievement(Base):
    __tablename__ = "user_achievements"
    id = Column(String(36), primary_key=True, default=uid)
    user_id = Column(String(36), ForeignKey("users.id", ondelete="CASCADE"), nullable=False)
    definition_id = Column(String(36), ForeignKey("achievement_definitions.id"), nullable=False)
    evidence_note = Column(Text, default="")
    verification = Column(String(30), default="self_reported")  # self_reported, community_witnessed, organiser_confirmed, official_result
    club_id = Column(String(36), ForeignKey("clubs.id"), nullable=True)
    event_id = Column(String(36), ForeignKey("events.id"), nullable=True)
    awarded_at = Column(DateTime, default=now)

class Challenge(Base):
    __tablename__ = "challenges"
    id = Column(String(36), primary_key=True, default=uid)
    title = Column(String(200), nullable=False)
    description = Column(Text, default="")
    starts_at = Column(DateTime, nullable=False)
    ends_at = Column(DateTime, nullable=False)
    is_collective = Column(Boolean, default=False)
    target_count = Column(Integer, default=1)
    created_by = Column(String(36), ForeignKey("users.id"), nullable=False)

class ChallengeParticipant(Base):
    __tablename__ = "challenge_participants"
    id = Column(String(36), primary_key=True, default=uid)
    challenge_id = Column(String(36), ForeignKey("challenges.id", ondelete="CASCADE"), nullable=False)
    user_id = Column(String(36), ForeignKey("users.id", ondelete="CASCADE"), nullable=False)
    progress = Column(Integer, default=0)
    __table_args__ = (UniqueConstraint("challenge_id","user_id"),)

class ProfessionalProfile(Base):
    __tablename__ = "professional_profiles"
    id = Column(String(36), primary_key=True, default=uid)
    user_id = Column(String(36), ForeignKey("users.id", ondelete="CASCADE"), unique=True, nullable=False)
    headline = Column(String(300), default="")
    description = Column(Text, default="")
    operating_location = Column(String(100), default="")
    service_radius_km = Column(Float, default=10)
    qualifications = Column(Text, default="")
    experience_years = Column(Integer, default=0)
    specialities = Column(JSON, default=list)
    certifications = Column(Text, default="")
    insurance_info = Column(Text, default="")
    first_aid_info = Column(Text, default="")
    verification_status = Column(String(20), default="unverified")  # unverified, pending, verified, rejected, expired
    verification_notes = Column(Text, default="")
    verified_at = Column(DateTime, nullable=True)
    created_at = Column(DateTime, default=now)

class ProfessionalCredential(Base):
    __tablename__ = "professional_credentials"
    id = Column(String(36), primary_key=True, default=uid)
    professional_id = Column(String(36), ForeignKey("professional_profiles.id", ondelete="CASCADE"), nullable=False)
    credential_type = Column(String(50), nullable=False)
    awarding_org = Column(String(200), default="")
    document_url = Column(String(500), default="")
    status = Column(String(20), default="pending")
    expires_at = Column(DateTime, nullable=True)

class ProfessionalService(Base):
    __tablename__ = "professional_services"
    id = Column(String(36), primary_key=True, default=uid)
    professional_id = Column(String(36), ForeignKey("professional_profiles.id", ondelete="CASCADE"), nullable=False)
    title = Column(String(200), nullable=False)
    description = Column(Text, default="")
    price_pence = Column(Integer, default=0)
    currency = Column(String(10), default="GBP")
    duration_minutes = Column(Integer, default=60)
    location = Column(String(200), default="")
    max_participants = Column(Integer, default=1)
    is_active = Column(Boolean, default=True)
    created_at = Column(DateTime, default=now)

class AvailabilitySlot(Base):
    __tablename__ = "availability_slots"
    id = Column(String(36), primary_key=True, default=uid)
    professional_id = Column(String(36), ForeignKey("professional_profiles.id", ondelete="CASCADE"), nullable=False)
    service_id = Column(String(36), ForeignKey("professional_services.id"), nullable=True)
    starts_at = Column(DateTime, nullable=False)
    ends_at = Column(DateTime, nullable=False)
    is_booked = Column(Boolean, default=False)

class Enquiry(Base):
    __tablename__ = "enquiries"
    id = Column(String(36), primary_key=True, default=uid)
    professional_id = Column(String(36), ForeignKey("professional_profiles.id", ondelete="CASCADE"), nullable=False)
    from_user_id = Column(String(36), ForeignKey("users.id", ondelete="CASCADE"), nullable=False)
    message = Column(Text, nullable=False)
    status = Column(String(20), default="open")
    created_at = Column(DateTime, default=now)

class Booking(Base):
    __tablename__ = "bookings"
    id = Column(String(36), primary_key=True, default=uid)
    professional_id = Column(String(36), ForeignKey("professional_profiles.id", ondelete="CASCADE"), nullable=False)
    service_id = Column(String(36), ForeignKey("professional_services.id"), nullable=True)
    slot_id = Column(String(36), ForeignKey("availability_slots.id"), nullable=True)
    client_id = Column(String(36), ForeignKey("users.id", ondelete="CASCADE"), nullable=False)
    status = Column(String(20), default="requested")  # requested, confirmed, cancelled, completed
    price_pence = Column(Integer, default=0)
    created_at = Column(DateTime, default=now)

class Review(Base):
    __tablename__ = "reviews"
    id = Column(String(36), primary_key=True, default=uid)
    professional_id = Column(String(36), ForeignKey("professional_profiles.id", ondelete="CASCADE"), nullable=False)
    reviewer_id = Column(String(36), ForeignKey("users.id", ondelete="CASCADE"), nullable=False)
    booking_id = Column(String(36), ForeignKey("bookings.id"), nullable=True)
    rating = Column(Integer, nullable=False)
    professionalism = Column(Integer, default=0)
    communication = Column(Integer, default=0)
    organisation = Column(Integer, default=0)
    content = Column(Text, default="")
    created_at = Column(DateTime, default=now)

class PaymentRecord(Base):
    __tablename__ = "payment_records"
    id = Column(String(36), primary_key=True, default=uid)
    booking_id = Column(String(36), ForeignKey("bookings.id"), nullable=True)
    event_id = Column(String(36), ForeignKey("events.id"), nullable=True)
    provider = Column(String(30), default="sandbox")  # sandbox, stripe
    provider_ref = Column(String(200), default="")
    amount_pence = Column(Integer, default=0)
    currency = Column(String(10), default="GBP")
    status = Column(String(20), default="pending")  # pending, succeeded, refunded, failed
    created_at = Column(DateTime, default=now)

class Report(Base):
    __tablename__ = "reports"
    id = Column(String(36), primary_key=True, default=uid)
    reporter_id = Column(String(36), ForeignKey("users.id", ondelete="CASCADE"), nullable=False)
    target_type = Column(String(30), nullable=False)  # post, comment, profile, club, event, professional, message, media
    target_id = Column(String(36), nullable=False)
    category = Column(String(50), nullable=False)
    details = Column(Text, default="")
    status = Column(String(20), default="open")  # open, in_review, resolved, dismissed
    created_at = Column(DateTime, default=now)

class ModerationCase(Base):
    __tablename__ = "moderation_cases"
    id = Column(String(36), primary_key=True, default=uid)
    report_id = Column(String(36), ForeignKey("reports.id"), nullable=True)
    action = Column(String(50), default="")
    notes = Column(Text, default="")
    decided_by = Column(String(36), ForeignKey("users.id"), nullable=True)
    created_at = Column(DateTime, default=now)

class DeviceRegistration(Base):
    __tablename__ = "device_registrations"
    id = Column(String(36), primary_key=True, default=uid)
    user_id = Column(String(36), ForeignKey("users.id", ondelete="CASCADE"), nullable=False)
    platform = Column(String(20), default="ios")  # ios, android
    device_token = Column(String(500), nullable=False)
    created_at = Column(DateTime, default=now)

class ConsentRecord(Base):
    __tablename__ = "consent_records"
    id = Column(String(36), primary_key=True, default=uid)
    user_id = Column(String(36), ForeignKey("users.id", ondelete="CASCADE"), nullable=False)
    consent_type = Column(String(50), nullable=False)
    granted = Column(Boolean, default=True)
    created_at = Column(DateTime, default=now)

class AuditEvent(Base):
    __tablename__ = "audit_events"
    id = Column(String(36), primary_key=True, default=uid)
    actor_id = Column(String(36), default="")
    action = Column(String(100), nullable=False)
    target_type = Column(String(50), default="")
    target_id = Column(String(36), default="")
    details = Column(Text, default="")
    created_at = Column(DateTime, default=now)

class PendingSyncOperation(Base):
    __tablename__ = "pending_sync_operations"
    id = Column(String(36), primary_key=True, default=uid)
    user_id = Column(String(36), ForeignKey("users.id", ondelete="CASCADE"), nullable=False)
    operation_type = Column(String(50), nullable=False)
    idempotency_key = Column(String(100), unique=True, nullable=False)
    payload = Column(JSON, default=dict)
    status = Column(String(20), default="pending")  # pending, completed, failed, conflict
    error = Column(Text, default="")
    created_at = Column(DateTime, default=now)

class RateLimitBucket(Base):
    __tablename__ = 'rate_limit_buckets'
    key = Column(String(64), primary_key=True)
    window = Column(Integer, primary_key=True)
    count = Column(Integer, nullable=False, default=0)
    expires_at = Column(Integer, nullable=False, index=True)

class PostOperation(Base):
    """Durable idempotency ledger for successfully submitted text posts."""
    __tablename__ = 'post_operations'
    user_id = Column(String(36), ForeignKey('users.id', ondelete='CASCADE'), primary_key=True)
    operation_key = Column(String(36), primary_key=True)
    payload_hash = Column(String(64), nullable=False)
    post_id = Column(String(36), ForeignKey('posts.id', ondelete='SET NULL'), nullable=True)
    created_at = Column(DateTime, default=now, nullable=False)

class ClubOwnershipTransfer(Base):
    """Two-party ownership offer. Exactly one pending offer per club."""
    __tablename__ = 'club_ownership_transfers'
    id = Column(String(36), primary_key=True, default=uid)
    club_id = Column(String(36), ForeignKey('clubs.id', ondelete='CASCADE'), nullable=False)
    offered_by = Column(String(36), ForeignKey('users.id', ondelete='CASCADE'), nullable=False)
    candidate_id = Column(String(36), ForeignKey('users.id', ondelete='CASCADE'), nullable=False)
    status = Column(String(20), nullable=False, default='pending')
    created_at = Column(DateTime, nullable=False, default=now)
    resolved_at = Column(DateTime, nullable=True)
    __table_args__ = (
        Index('uq_club_pending_transfer', 'club_id', unique=True,
              sqlite_where=text("status = 'pending'"),
              postgresql_where=text("status = 'pending'")),
        Index('ix_club_transfer_candidate_status', 'candidate_id', 'status'),
    )
