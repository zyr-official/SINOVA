import os, sqlite3, secrets, hashlib, hmac, json, base64, time, uuid, re
from pathlib import Path
from contextlib import contextmanager
from typing import Optional
from fastapi import FastAPI, HTTPException, Depends, Header
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import HTMLResponse, FileResponse
from telethon import TelegramClient
from telethon.sessions import StringSession
from telethon.tl.types import PeerChannel
from pydantic import BaseModel, Field
import boto3
from botocore.config import Config

DB_PATH = os.getenv("SINOVA_DB", "/data/sinova.db")
ADMIN_USER = os.getenv("SINOVA_ADMIN_USER", "admin")
ADMIN_PASSWORD = os.getenv("SINOVA_ADMIN_PASSWORD", "")
TOKEN_SECRET = os.getenv("SINOVA_TOKEN_SECRET", "")
if not ADMIN_PASSWORD or len(ADMIN_PASSWORD) < 14:
    raise RuntimeError("Set SINOVA_ADMIN_PASSWORD to a strong password of at least 14 characters")
if len(TOKEN_SECRET) < 32:
    raise RuntimeError("Set SINOVA_TOKEN_SECRET to a random secret of at least 32 characters")

app = FastAPI(title="SINOVA API", version="1.0.0")
app.add_middleware(CORSMiddleware, allow_origins=os.getenv("SINOVA_CORS_ORIGINS", "*").split(","), allow_methods=["GET","POST","PUT","DELETE"], allow_headers=["Authorization","Content-Type"])

@contextmanager
def db():
    Path(DB_PATH).parent.mkdir(parents=True, exist_ok=True)
    conn = sqlite3.connect(DB_PATH)
    conn.row_factory = sqlite3.Row
    conn.execute("PRAGMA foreign_keys=ON")
    try:
        yield conn
        conn.commit()
    finally:
        conn.close()

def init_db():
    with db() as c:
        c.execute("""CREATE TABLE IF NOT EXISTS titles(
          id INTEGER PRIMARY KEY AUTOINCREMENT, slug TEXT UNIQUE NOT NULL, title TEXT NOT NULL,
          type TEXT NOT NULL CHECK(type IN ('movie','series')), synopsis TEXT NOT NULL DEFAULT '',
          year INTEGER, genre TEXT NOT NULL DEFAULT '', poster_url TEXT NOT NULL DEFAULT '',
          stream_url TEXT NOT NULL DEFAULT '', published INTEGER NOT NULL DEFAULT 0,
          created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP)""")
        c.execute("""CREATE TABLE IF NOT EXISTS episodes(
          id INTEGER PRIMARY KEY AUTOINCREMENT, title_id INTEGER NOT NULL REFERENCES titles(id) ON DELETE CASCADE,
          season INTEGER NOT NULL, episode INTEGER NOT NULL, name TEXT NOT NULL,
          stream_url TEXT NOT NULL DEFAULT '', UNIQUE(title_id,season,episode))""")

init_db()

def b64(data: bytes) -> str:
    return base64.urlsafe_b64encode(data).rstrip(b"=").decode()

def token_for(username: str) -> str:
    payload = b64(json.dumps({"sub":username,"exp":int(time.time())+43200}).encode())
    sig = b64(hmac.new(TOKEN_SECRET.encode(), payload.encode(), hashlib.sha256).digest())
    return payload+"."+sig

def require_admin(authorization: Optional[str] = Header(default=None)):
    if not authorization or not authorization.startswith("Bearer "):
        raise HTTPException(401, "ورود مدیر لازم است")
    try:
        payload, sig = authorization[7:].split(".",1)
        expected = b64(hmac.new(TOKEN_SECRET.encode(), payload.encode(), hashlib.sha256).digest())
        data = json.loads(base64.urlsafe_b64decode(payload+"="*((4-len(payload)%4)%4)))
        if not hmac.compare_digest(sig, expected) or data["exp"] < time.time() or data["sub"] != ADMIN_USER:
            raise ValueError()
    except Exception:
        raise HTTPException(401, "نشست نامعتبر یا منقضی شده است")
    return data["sub"]

class Login(BaseModel):
    username: str
    password: str

class TitleIn(BaseModel):
    slug: str = Field(min_length=2, max_length=100, pattern=r"^[a-z0-9-]+$")
    title: str = Field(min_length=1, max_length=180)
    type: str
    synopsis: str = ""
    year: Optional[int] = None
    genre: str = ""
    poster_url: str = ""
    stream_url: str = ""
    published: bool = False

class EpisodeIn(BaseModel):
    season: int = Field(ge=1)
    episode: int = Field(ge=1)
    name: str
    stream_url: str = ""


TELEGRAM_API_ID = os.getenv("TELEGRAM_API_ID", "")
TELEGRAM_API_HASH = os.getenv("TELEGRAM_API_HASH", "")
TELEGRAM_SESSION = os.getenv("TELEGRAM_SESSION", "")
MEDIA_DIR = Path(os.getenv("SINOVA_MEDIA_DIR", "/data/media"))
MEDIA_DIR.mkdir(parents=True, exist_ok=True)

def parse_telegram_post(url: str):
    value = url.strip()
    match = re.fullmatch(r"https?://(?:www\.)?t\.me/(?:s/)?([A-Za-z0-9_]+)/([0-9]+)/?", value)
    if match:
        return match.group(1), int(match.group(2))
    match = re.fullmatch(r"https?://(?:www\.)?t\.me/c/([0-9]+)/([0-9]+)/?", value)
    if match:
        return int(match.group(1)), int(match.group(2))
    raise HTTPException(422, "لینک پست تلگرام معتبر نیست")

async def download_telegram_post(url: str):
    if not (TELEGRAM_API_ID and TELEGRAM_API_HASH and TELEGRAM_SESSION):
        raise HTTPException(503, "اتصال تلگرام هنوز روی سرور تنظیم نشده است")
    try:
        api_id = int(TELEGRAM_API_ID)
    except ValueError:
        raise HTTPException(500, "TELEGRAM_API_ID باید عددی باشد")
    peer, message_id = parse_telegram_post(url)
    client = TelegramClient(StringSession(TELEGRAM_SESSION), api_id, TELEGRAM_API_HASH)
    try:
        await client.connect()
        if not await client.is_user_authorized():
            raise HTTPException(503, "نشست تلگرام معتبر نیست؛ باید یک‌بار وارد حساب تلگرام شوی")
        entity = await client.get_entity(PeerChannel(peer) if isinstance(peer, int) else peer)
        message = await client.get_messages(entity, ids=message_id)
        if not message or not message.media:
            raise HTTPException(404, "در این پست فایل ویدیویی پیدا نشد")
        mime_type = getattr(message.file, "mime_type", "") if message.file else ""
        if not mime_type.startswith("video/"):
            raise HTTPException(415, "این پست شامل فایل ویدیویی نیست")
        extension = (getattr(message.file, "ext", None) or ".mp4").lower()
        if extension not in (".mp4", ".mkv", ".webm", ".mov"):
            extension = ".mp4"
        filename = f"{uuid.uuid4().hex}{extension}"
        target = MEDIA_DIR / filename
        saved = await client.download_media(message, file=str(target))
        if not saved or not target.exists() or target.stat().st_size == 0:
            target.unlink(missing_ok=True)
            raise HTTPException(422, "دریافت ویدیو از این پست ممکن نشد")
        return filename
    except HTTPException:
        raise
    except Exception as exc:
        raise HTTPException(502, f"دریافت از تلگرام ناموفق بود: {str(exc)[:220]}")
    finally:
        await client.disconnect()

@app.post("/api/admin/telegram/import")
async def import_telegram_video(payload: dict, _=Depends(require_admin)):
    url = str(payload.get("url", "")).strip()
    if not url:
        raise HTTPException(422, "لینک پست تلگرام را وارد کن")
    filename = await download_telegram_post(url)
    public_base = os.getenv("SINOVA_PUBLIC_BASE_URL", "https://api.pingooshop.ir").rstrip("/")
    return {"ok": True, "stream_url": f"{public_base}/media/{filename}", "message": "ویدیو به سرور سینووا منتقل شد"}

@app.get("/media/{filename}")
def stream_imported_media(filename: str):
    if not re.fullmatch(r"[a-f0-9]{32}\.(?:mp4|mkv|webm|mov)", filename):
        raise HTTPException(404, "فایل پیدا نشد")
    path = MEDIA_DIR / filename
    if not path.is_file():
        raise HTTPException(404, "فایل پیدا نشد")
    return FileResponse(path, media_type={"mkv":"video/x-matroska","webm":"video/webm","mov":"video/quicktime"}.get(path.suffix[1:], "video/mp4"), filename=filename, content_disposition_type="inline")

@app.get("/health")
def health():
    return {"ok": True, "service":"sinova-api"}

@app.post("/api/admin/login")
def login(data: Login):
    if not hmac.compare_digest(data.username, ADMIN_USER) or not hmac.compare_digest(data.password, ADMIN_PASSWORD):
        raise HTTPException(401, "نام کاربری یا رمز عبور اشتباه است")
    return {"access_token": token_for(data.username), "token_type":"bearer", "expires_in":43200}

def title_dict(row):
    d = dict(row)
    d["published"] = bool(d["published"])
    return d

@app.get("/api/titles")
def titles(q: str = "", genre: str = "", kind: str = ""):
    sql = "SELECT * FROM titles WHERE published=1"
    args=[]
    if q:
        sql += " AND (title LIKE ? OR synopsis LIKE ? OR genre LIKE ?)"
        args += [f"%{q}%"]*3
    if genre:
        sql += " AND genre=?"; args.append(genre)
    if kind:
        sql += " AND type=?"; args.append(kind)
    sql += " ORDER BY created_at DESC"
    with db() as c:
        return [title_dict(r) for r in c.execute(sql,args).fetchall()]

@app.get("/api/titles/{title_id}")
def title_detail(title_id: int):
    with db() as c:
        row=c.execute("SELECT * FROM titles WHERE id=? AND published=1",(title_id,)).fetchone()
        if not row: raise HTTPException(404,"عنوان پیدا نشد")
        result=title_dict(row)
        result["episodes"]=[dict(e) for e in c.execute("SELECT id,season,episode,name,stream_url FROM episodes WHERE title_id=? ORDER BY season,episode",(title_id,)).fetchall()]
        return result

@app.get("/api/admin/titles")
def admin_titles(_=Depends(require_admin)):
    with db() as c: return [title_dict(r) for r in c.execute("SELECT * FROM titles ORDER BY id DESC").fetchall()]

@app.post("/api/admin/titles")
def create_title(data: TitleIn, _=Depends(require_admin)):
    if data.type not in ("movie","series"): raise HTTPException(422,"type must be movie or series")
    with db() as c:
        try:
            cur=c.execute("INSERT INTO titles(slug,title,type,synopsis,year,genre,poster_url,stream_url,published) VALUES(?,?,?,?,?,?,?,?,?)",
              (data.slug,data.title,data.type,data.synopsis,data.year,data.genre,data.poster_url,data.stream_url,int(data.published)))
            return {"id":cur.lastrowid}
        except sqlite3.IntegrityError: raise HTTPException(409,"این شناسه قبلاً ثبت شده است")

@app.put("/api/admin/titles/{title_id}")
def update_title(title_id: int, data: TitleIn, _=Depends(require_admin)):
    if data.type not in ("movie","series"): raise HTTPException(422,"type must be movie or series")
    with db() as c:
        cur=c.execute("UPDATE titles SET slug=?,title=?,type=?,synopsis=?,year=?,genre=?,poster_url=?,stream_url=?,published=? WHERE id=?",
          (data.slug,data.title,data.type,data.synopsis,data.year,data.genre,data.poster_url,data.stream_url,int(data.published),title_id))
        if not cur.rowcount: raise HTTPException(404,"عنوان پیدا نشد")
        return {"ok":True}

@app.delete("/api/admin/titles/{title_id}")
def delete_title(title_id: int, _=Depends(require_admin)):
    with db() as c:
        c.execute("PRAGMA foreign_keys=ON")
        cur=c.execute("DELETE FROM titles WHERE id=?",(title_id,))
        if not cur.rowcount: raise HTTPException(404,"عنوان پیدا نشد")
        return {"ok":True}

@app.get("/api/admin/titles/{title_id}")
def admin_title_detail(title_id: int, _=Depends(require_admin)):
    with db() as c:
        row = c.execute("SELECT * FROM titles WHERE id=?", (title_id,)).fetchone()
        if not row:
            raise HTTPException(404, "عنوان پیدا نشد")
        result = title_dict(row)
        result["episodes"] = [dict(e) for e in c.execute(
            "SELECT id,season,episode,name,stream_url FROM episodes WHERE title_id=? ORDER BY season,episode",
            (title_id,)
        ).fetchall()]
        return result

@app.post("/api/admin/titles/{title_id}/episodes")
def add_episode(title_id: int, data: EpisodeIn, _=Depends(require_admin)):
    with db() as c:
        if not c.execute("SELECT id FROM titles WHERE id=? AND type='series'",(title_id,)).fetchone():
            raise HTTPException(404,"سریال پیدا نشد")
        try:
            cur=c.execute("INSERT INTO episodes(title_id,season,episode,name,stream_url) VALUES(?,?,?,?,?)",
              (title_id,data.season,data.episode,data.name,data.stream_url))
            return {"id":cur.lastrowid}
        except sqlite3.IntegrityError: raise HTTPException(409,"این قسمت قبلاً ثبت شده است")
@app.put("/api/admin/episodes/{episode_id}")
def update_episode(episode_id: int, data: EpisodeIn, _=Depends(require_admin)):
    with db() as c:
        try:
            cur = c.execute("UPDATE episodes SET season=?,episode=?,name=?,stream_url=? WHERE id=?",
                (data.season,data.episode,data.name,data.stream_url,episode_id))
            if not cur.rowcount:
                raise HTTPException(404, "قسمت پیدا نشد")
            return {"ok": True}
        except sqlite3.IntegrityError:
            raise HTTPException(409, "این شماره فصل و قسمت قبلاً ثبت شده است")

@app.delete("/api/admin/episodes/{episode_id}")
def delete_episode(episode_id: int, _=Depends(require_admin)):
    with db() as c:
        cur = c.execute("DELETE FROM episodes WHERE id=?", (episode_id,))
        if not cur.rowcount:
            raise HTTPException(404, "قسمت پیدا نشد")
        return {"ok": True}



@app.post("/api/admin/uploads/presign")
def create_upload_url(payload: dict, _=Depends(require_admin)):
    account = os.getenv("R2_ACCOUNT_ID", "")
    access = os.getenv("R2_ACCESS_KEY_ID", "")
    secret = os.getenv("R2_SECRET_ACCESS_KEY", "")
    bucket = os.getenv("R2_BUCKET", "")
    public_base = os.getenv("R2_PUBLIC_BASE_URL", "").rstrip("/")
    if not all((account, access, secret, bucket, public_base)):
        raise HTTPException(503, "فضای ذخیره‌سازی R2 هنوز در تنظیمات سرور فعال نشده است")
    filename = str(payload.get("filename", "video.mp4"))
    content_type = str(payload.get("content_type", ""))
    allowed = {"video/mp4": ".mp4", "video/webm": ".webm", "video/quicktime": ".mov", "text/vtt": ".vtt"}
    if content_type not in allowed:
        raise HTTPException(415, "فرمت مجاز: MP4، WebM، MOV یا زیرنویس VTT")
    if content_type == "text/vtt" and not filename.lower().endswith(".vtt"):
        raise HTTPException(415, "فایل زیرنویس باید VTT باشد")
    if content_type != "text/vtt" and not filename.lower().endswith(tuple(allowed[content_type].split())):
        raise HTTPException(415, "پسوند فایل با نوع آن سازگار نیست")
    folder = "subtitles" if content_type == "text/vtt" else "videos"
    key = f"{folder}/{uuid.uuid4().hex}{allowed[content_type]}"
    client = boto3.client("s3", endpoint_url=f"https://{account}.r2.cloudflarestorage.com",
        aws_access_key_id=access, aws_secret_access_key=secret, region_name="auto",
        config=Config(signature_version="s3v4"))
    try:
        upload_url = client.generate_presigned_url("put_object", Params={
            "Bucket": bucket, "Key": key, "ContentType": content_type
        }, ExpiresIn=900)
    except Exception:
        raise HTTPException(502, "ساخت لینک آپلود ناموفق بود؛ تنظیمات R2 را بررسی کن")
    return {"upload_url": upload_url, "public_url": f"{public_base}/{key}", "key": key, "expires_in": 900}

@app.get("/admin", response_class=HTMLResponse)
def admin_page():
    return Path(__file__).with_name("admin.html").read_text(encoding="utf-8")
