from django.contrib import admin
from django.contrib.admin.views.decorators import staff_member_required
from django.urls import include, path
from django.views.generic import RedirectView, TemplateView
from oauth2_provider import views as oauth
from oauth2_provider.urls import oidc_urlpatterns

from accounts import views
from accounts import branding
from accounts import login_factors, mobile
from accounts import android, consent, recovery_codes
from accounts.api import ProfilePicture, Records

admin.site.login = staff_member_required(
    RedirectView.as_view(url="/developer/"), login_url="account_login",
)

oauth_patterns = [
    path("authorize/", consent.ConfirmedAuthorization.as_view(), name="authorize"),
    path("token/", oauth.TokenView.as_view(), name="token"),
    path("revoke_token/", oauth.RevokeTokenView.as_view(), name="revoke-token"),
    *oidc_urlpatterns,
]

urlpatterns = [
    path("", views.home, name="home"),
    path(".well-known/assetlinks.json", android.asset_links),
    path("android/update.json", android.update_info, name="android_update"),
    path("android/activity-notice/", android.activity_notice, name="android_activity_notice"),
    path("android/widget-summary/", android.widget_summary, name="android_widget_summary"),
    path("download/fuff-id.apk", android.download, name="android_download"),
    path("freigabe/<uuid:pk>/methoden/", consent.methods, name="consent_methods"),
    path("freigabe/<uuid:pk>/email/", consent.email_confirmation, name="consent_email"),
    path("freigabe/<uuid:pk>/", consent.finish, name="finish_consent"),
    path("account/", views.dashboard, name="dashboard"),
    path("account/profil/", views.dashboard, {"section": "profil"}, name="account_profile"),
    path("account/sicherheit/", views.dashboard, {"section": "sicherheit"}, name="account_security"),
    path("account/geraete/", views.dashboard, {"section": "geraete"}, name="account_devices"),
    path("accounts/zwei-faktor/", login_factors.verify, name="second_factor"),
    path("account/einstellungen/zwei-faktor/", login_factors.settings_page, name="two_factor_settings"),
    path("account/einstellungen/zwei-faktor/email/", login_factors.update_email, name="two_factor_email"),
    path("account/profil/bild-entfernen/", views.remove_avatar, name="remove_avatar"),
    path("account/profil/e-mail-aendern/", mobile.begin_email_change, name="begin_email_change"),
    path("account/einstellungen/kontocheck/", views.account_check, name="account_check"),
    path("account/aktivitaeten/", views.activity, name="account_activity"),
    path("account/apps/<int:pk>/", views.app_detail, name="account_app_detail"),
    path("account/apps/", views.dashboard, {"section": "apps"}, name="account_apps"),
    path("account/einstellungen/", views.dashboard, {"section": "einstellungen"}, name="account_settings"),
    path("account/bestaetigung/methoden/", mobile.confirmation_methods, name="mobile_confirmation_methods"),
    path("sicherheit/", TemplateView.as_view(template_name="security.html"), name="security"),
    path("apps/", TemplateView.as_view(template_name="apps.html"), name="apps"),
    path("dokumentation/", TemplateView.as_view(template_name="integration.html"), name="documentation"),
    path("status/", views.status_page, name="status"),
    path("avatar/", views.avatar, name="avatar"),
    path("devices/end-other/", views.end_other_devices, name="end_other_devices"),
    path("devices/<int:pk>/end/", views.end_device, name="end_device"),
    path("devices/end-all/", views.end_all, name="end_all"),
    path("apps/<int:pk>/disconnect/", views.disconnect, name="disconnect"),
    path("delete/", views.delete_account, name="delete_account"),
    path("api/v1/clients/<str:client_id>/", branding.metadata, name="app_metadata"),
    path("api/v1/clients/<str:client_id>/logo/", branding.logo, name="app_logo"),
    path("fusch/callback/", views.fusch_callback, name="fusch_callback"),
    path("health/", views.health, name="health"),
    path("developer/integration/", admin.site.admin_view(TemplateView.as_view(template_name="integration.html"))),
    path("developer/", admin.site.urls),
    path("accounts/email/", mobile.ProtectedEmailView.as_view(), name="account_email"),
    path("accounts/2fa/recovery-codes/", recovery_codes.overview, name="mfa_view_recovery_codes"),
    path("accounts/2fa/recovery-codes/generate/", recovery_codes.reset, name="mfa_generate_recovery_codes"),
    path("accounts/2fa/recovery-codes/download/", recovery_codes.legacy_download, name="mfa_download_recovery_codes"),
    path("accounts/2fa/recovery-codes/reveal/", recovery_codes.reveal, name="reveal_recovery_codes"),
    path("accounts/", include("allauth.urls")),
    path("", include((oauth_patterns, "oauth2_provider"))),
    path("api/v1/profile-picture/", ProfilePicture.as_view(), name="api_profile_picture"),
    path("api/v1/records/", Records.as_view(), name="records"),
    path("api/v1/records/<slug:key>/", Records.as_view(), name="record"),
]

urlpatterns.insert(0, path("accounts/password/reset/", views.password_reset))
urlpatterns.append(path("recovery/", views.recovery))
