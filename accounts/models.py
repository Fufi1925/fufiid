import uuid

from django.contrib.auth.models import AbstractUser
from django.db import models
from django.db.models.functions import Lower


class User(AbstractUser):
    id = models.UUIDField(primary_key=True, default=uuid.uuid4, editable=False)
    email = models.EmailField()
    avatar = models.BinaryField(blank=True, default=bytes, editable=False)

    class Meta:
        constraints = [
            models.UniqueConstraint(Lower("email"), name="unique_account_email"),
            models.UniqueConstraint(Lower("username"), name="unique_account_username"),
        ]


class SecurityEvent(models.Model):
    user = models.ForeignKey(User, on_delete=models.CASCADE)
    action = models.CharField(max_length=80)
    detail = models.CharField(max_length=150, blank=True)
    created = models.DateTimeField(auto_now_add=True)


class DeviceSession(models.Model):
    user = models.ForeignKey(User, on_delete=models.CASCADE)
    key = models.CharField(max_length=40, unique=True)
    label = models.CharField(max_length=150)
    created = models.DateTimeField(auto_now_add=True)


class AppPolicy(models.Model):
    application = models.OneToOneField("oauth2_provider.Application", on_delete=models.CASCADE)
    scopes = models.CharField(max_length=100, default="openid profile")
    icon = models.BinaryField(blank=True, default=bytes, editable=False)


class AppRecord(models.Model):
    user = models.ForeignKey(User, on_delete=models.CASCADE)
    application = models.ForeignKey("oauth2_provider.Application", on_delete=models.CASCADE)
    key = models.SlugField(max_length=64)
    value = models.JSONField(null=True)
    version = models.PositiveBigIntegerField(default=1)
    deleted = models.BooleanField(default=False)
    updated = models.DateTimeField(auto_now=True)

    class Meta:
        constraints = [models.UniqueConstraint(fields=["user", "application", "key"], name="unique_record")]


class TestParticipant(models.Model):
    email = models.EmailField(unique=True, verbose_name="E-Mail-Adresse")

    class Meta:
        verbose_name = "Testfreigabe"
        verbose_name_plural = "Testfreigaben"

    def __str__(self):
        return self.email


class PendingConsent(models.Model):
    id = models.UUIDField(primary_key=True, default=uuid.uuid4, editable=False)
    user = models.ForeignKey(User, on_delete=models.CASCADE)
    session = models.CharField(max_length=40)
    fields = models.JSONField()
    started = models.FloatField(db_index=True)
    method = models.CharField(max_length=16)
    confirmed = models.BooleanField(default=False)


class EmailSecondFactor(models.Model):
    user = models.OneToOneField(User, on_delete=models.CASCADE)
    address = models.EmailField()


class EmailLoginChallenge(models.Model):
    id = models.UUIDField(primary_key=True, default=uuid.uuid4, editable=False)
    user = models.ForeignKey(User, on_delete=models.CASCADE)
    session_key = models.CharField(max_length=40)
    digest = models.CharField(max_length=64)
    sent = models.DateTimeField()
    attempts = models.PositiveSmallIntegerField(default=0)
