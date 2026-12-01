from sqlalchemy import Column, Integer, String, Boolean, DateTime, Float, ForeignKey
from sqlalchemy.orm import DeclarativeBase, Mapped, mapped_column
from datetime import datetime, timezone


class Base(DeclarativeBase):
    pass


class Bot(Base):
    __tablename__ = 'bots'

    id: Mapped[int] = mapped_column(Integer, primary_key=True, index=True)
    owner_id: Mapped[int | None] = mapped_column(Integer, index=True)
    token_hash: Mapped[str | None] = mapped_column(String, unique=True, index=True)
    name: Mapped[str | None] = mapped_column(String)
    username: Mapped[str | None] = mapped_column(String, unique=True)
    about: Mapped[str | None] = mapped_column(String)
    description: Mapped[str | None] = mapped_column(String)
    botpic_url: Mapped[str | None] = mapped_column(String)
    is_inline: Mapped[bool | None] = mapped_column(Boolean, default=False)
    webhook_url: Mapped[str | None] = mapped_column(String)
    webhook_secret: Mapped[str | None] = mapped_column(String)
    created_at: Mapped[datetime | None] = mapped_column(
        DateTime, default=lambda: datetime.now(timezone.utc).replace(tzinfo=None)
    )

class BotCommand(Base):
    __tablename__ = 'bot_commands'
    
    id = Column(Integer, primary_key=True, index=True)
    bot_id = Column(Integer, ForeignKey('bots.id'))
    command = Column(String)
    description = Column(String)
    scope = Column(String, default='default') # default, all_private_chats, all_group_chats, chat_administrators

class BotMiniApp(Base):
    __tablename__ = 'bot_mini_apps'
    
    id = Column(Integer, primary_key=True, index=True)
    bot_id = Column(Integer, ForeignKey('bots.id'))
    short_name = Column(String)
    title = Column(String)
    description = Column(String)
    photo_url = Column(String, nullable=True)
    url = Column(String)

class BotPaymentProvider(Base):
    __tablename__ = 'bot_payment_providers'
    
    id = Column(Integer, primary_key=True, index=True)
    bot_id = Column(Integer, ForeignKey('bots.id'))
    provider_type = Column(String) # yookassa, stripe, donationalerts, kofi
    credentials_json = Column(String) # encrypted credentials
    is_active = Column(Boolean, default=True)

class BotTransaction(Base):
    __tablename__ = 'bot_transactions'
    
    id = Column(Integer, primary_key=True, index=True)
    bot_id = Column(Integer, ForeignKey('bots.id'))
    user_id = Column(Integer)
    amount = Column(Float)
    currency = Column(String)
    provider = Column(String)
    status = Column(String, default='pending') # pending, paid, failed
    external_tx_id = Column(String, nullable=True)
    created_at = Column(DateTime, default=datetime.utcnow)
