from contextlib import asynccontextmanager

from fastapi import FastAPI
from starlette.middleware.trustedhost import TrustedHostMiddleware

from nyota_control.api.admin.auth import router as admin_auth_router
from nyota_control.api.admin.devices import router as admin_devices_router
from nyota_control.api.admin.tokens import router as admin_tokens_router
from nyota_control.api.device import router as device_router
from nyota_control.api.enrolment import router as enrolment_router
from nyota_control.api.health import router as health_router
from nyota_control.config import Settings, get_settings
from nyota_control.db.session import build_engine, build_session_factory
from nyota_control.peers.fake import FakePeerManager


def create_app(settings: Settings | None = None, peer_manager=None) -> FastAPI:
    settings = settings or get_settings()
    engine = build_engine(settings.database_url)
    session_factory = build_session_factory(engine)

    @asynccontextmanager
    async def lifespan(app: FastAPI):
        yield
        engine.dispose()

    app = FastAPI(title="Nyota Control", version="0.1.0", lifespan=lifespan)
    app.state.settings = settings
    app.state.engine = engine
    app.state.session_factory = session_factory
    app.state.peer_manager = peer_manager or FakePeerManager()
    app.add_middleware(TrustedHostMiddleware, allowed_hosts=settings.trusted_hosts)
    app.include_router(health_router)
    app.include_router(admin_auth_router, prefix="/api/v1")
    app.include_router(enrolment_router, prefix="/api/v1")
    app.include_router(admin_tokens_router, prefix="/api/v1")
    app.include_router(device_router, prefix="/api/v1")
    app.include_router(admin_devices_router, prefix="/api/v1")
    return app


app = create_app()
