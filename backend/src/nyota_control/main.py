import logging
from contextlib import asynccontextmanager
from pathlib import Path

from fastapi import FastAPI
from fastapi.staticfiles import StaticFiles
from starlette.middleware.trustedhost import TrustedHostMiddleware

from nyota_control.admin.auth import router as admin_ui_router
from nyota_control.admin.routes import router as admin_pages_router

from nyota_control.adguard.fake import NullAdGuardClient
from nyota_control.adguard.http import HttpAdGuardClient
from nyota_control.api.admin.allowlist import router as admin_allowlist_router
from nyota_control.api.admin.audit import router as admin_audit_router
from nyota_control.api.admin.auth import router as admin_auth_router
from nyota_control.api.admin.devices import router as admin_devices_router
from nyota_control.api.admin.pairings import router as admin_pairings_router
from nyota_control.api.admin.ops import router as admin_ops_router
from nyota_control.api.admin.overview import router as admin_overview_router
from nyota_control.api.admin.policies import router as admin_policies_router
from nyota_control.api.admin.query_log import router as admin_query_log_router
from nyota_control.api.admin.system import router as admin_system_router
from nyota_control.api.admin.tokens import router as admin_tokens_router
from nyota_control.api.admin.users import router as admin_users_router
from nyota_control.api.device import router as device_router
from nyota_control.api.enrolment import router as enrolment_router
from nyota_control.api.health import router as health_router
from nyota_control.api.internal import router as internal_router
from nyota_control.config import Settings, get_settings
from nyota_control.db.session import build_engine, build_session_factory
from nyota_control.peers.fake import FakePeerManager
from nyota_control.peers.helper import HelperPeerManager
from nyota_control.peers.wg_cli import WgCliPeerManager
from nyota_control.services.policies import seed_policies
from nyota_control.services.reconcile import reconcile_peers

logger = logging.getLogger("nyota_control")


def build_peer_manager(settings: Settings):
    if settings.env == "test":
        return FakePeerManager()
    if settings.wg_helper:
        return HelperPeerManager(settings.wg_helper)
    return WgCliPeerManager(settings.wg_interface)


def build_adguard_client(settings: Settings):
    if settings.adguard_username and settings.adguard_password:
        return HttpAdGuardClient(settings)
    return NullAdGuardClient()


def create_app(
    settings: Settings | None = None,
    peer_manager=None,
    adguard_client=None,
) -> FastAPI:
    settings = settings or get_settings()
    settings.validate_network_contract()
    engine = build_engine(settings.database_url)
    session_factory = build_session_factory(engine)

    @asynccontextmanager
    async def lifespan(app: FastAPI):
        try:
            with session_factory() as session:
                seed_policies(session)
        except Exception as error:
            app.state.startup_errors.append("policy_seed")
            logger.exception("Policy seeding failed: %s", error)
        if settings.env != "test":
            try:
                with session_factory() as session:
                    reconcile_peers(session, app.state.peer_manager)
            except Exception as error:
                app.state.reconcile_failed = True
                logger.exception("WireGuard reconciliation failed: %s", error)
        yield
        engine.dispose()

    docs_url = "/docs" if settings.docs_enabled else None
    app = FastAPI(
        title="Nyota Control",
        version="0.1.0",
        lifespan=lifespan,
        docs_url=docs_url,
        redoc_url="/redoc" if settings.docs_enabled else None,
        openapi_url="/openapi.json" if settings.docs_enabled else None,
    )
    app.state.settings = settings
    app.state.engine = engine
    app.state.session_factory = session_factory
    app.state.peer_manager = peer_manager or build_peer_manager(settings)
    app.state.adguard_client = adguard_client or build_adguard_client(settings)
    app.state.startup_errors: list[str] = []
    app.state.reconcile_failed = False
    app.mount(
        "/admin/static",
        StaticFiles(directory=str(Path(__file__).resolve().parent / "static" / "admin")),
        name="admin-static",
    )
    app.add_middleware(TrustedHostMiddleware, allowed_hosts=settings.trusted_hosts)
    app.include_router(health_router)
    app.include_router(internal_router)
    app.include_router(admin_ui_router)
    app.include_router(admin_pages_router)
    app.include_router(admin_auth_router, prefix="/api/v1")
    app.include_router(enrolment_router, prefix="/api/v1")
    app.include_router(admin_tokens_router, prefix="/api/v1")
    app.include_router(admin_users_router, prefix="/api/v1")
    app.include_router(device_router, prefix="/api/v1")
    app.include_router(admin_devices_router, prefix="/api/v1")
    app.include_router(admin_pairings_router, prefix="/api/v1")
    app.include_router(admin_ops_router, prefix="/api/v1")
    app.include_router(admin_policies_router, prefix="/api/v1")
    app.include_router(admin_overview_router, prefix="/api/v1")
    app.include_router(admin_audit_router, prefix="/api/v1")
    app.include_router(admin_allowlist_router, prefix="/api/v1")
    app.include_router(admin_system_router, prefix="/api/v1")
    app.include_router(admin_query_log_router, prefix="/api/v1")
    return app


app = create_app()
