import json

from django.db import transaction
from django.http import HttpResponse
from django.shortcuts import get_object_or_404
from oauth2_provider.contrib.rest_framework import TokenHasScope
from rest_framework import status
from rest_framework.exceptions import ValidationError
from rest_framework.response import Response
from rest_framework.views import APIView

from .models import AppPolicy, AppRecord


class Records(APIView):
    permission_classes = [TokenHasScope]
    required_scopes = ["data"]

    def records(self, request):
        application = request.auth.application
        policy = get_object_or_404(AppPolicy, application=application)
        if "data" not in policy.scopes.split():
            self.permission_denied(request)
        return AppRecord.objects.filter(user=request.user, application=application)

    @staticmethod
    def serialize(record):
        return {
            "key": record.key, "value": record.value, "version": record.version,
            "deleted": record.deleted, "updated": record.updated,
        }

    def get(self, request, key=None):
        records = self.records(request)
        if key is not None:
            return Response(self.serialize(get_object_or_404(records, key=key, deleted=False)))
        return Response([self.serialize(record) for record in records.order_by("key")])

    @transaction.atomic
    def put(self, request, key):
        records = self.records(request)
        if len(key) > 64 or not isinstance(request.data, dict) or "value" not in request.data:
            raise ValidationError("Ungültiger Schlüssel oder fehlender Wert.")
        if len(json.dumps(request.data["value"], ensure_ascii=False).encode()) > 8192:
            raise ValidationError("Pro Eintrag sind maximal 8 KiB möglich.")
        record = records.select_for_update().filter(key=key).first()
        version = record.version if record else 0
        if request.headers.get("If-Match") != f'"{version}"':
            return Response({"version": version}, status=status.HTTP_412_PRECONDITION_FAILED)
        if record is None:
            if records.count() >= 128:
                return Response({"detail": "Speicherlimit erreicht."}, status=409)
            record = AppRecord(user=request.user, application=request.auth.application, key=key)
        record.value = request.data["value"]
        record.deleted = False
        record.version = version + 1
        record.save()
        return Response(self.serialize(record), status=200 if version else 201)

    @transaction.atomic
    def delete(self, request, key):
        record = get_object_or_404(self.records(request).select_for_update(), key=key, deleted=False)
        if request.headers.get("If-Match") != f'"{record.version}"':
            return Response({"version": record.version}, status=412)
        record.value = None
        record.deleted = True
        record.version += 1
        record.save()
        return Response(self.serialize(record))


class ProfilePicture(APIView):
    permission_classes = [TokenHasScope]
    required_scopes = ["picture"]

    def get(self, request):
        if not request.auth.application_id or not AppPolicy.objects.filter(
                application_id=request.auth.application_id, scopes__isnull=False).exists():
            self.permission_denied(request)
        policy = AppPolicy.objects.get(application_id=request.auth.application_id)
        if "picture" not in policy.scopes.split():
            self.permission_denied(request)
        if not request.user.avatar:
            return Response(status=status.HTTP_404_NOT_FOUND)
        response = HttpResponse(bytes(request.user.avatar), content_type="image/jpeg")
        response["Cache-Control"] = "private, no-store"
        response["X-Content-Type-Options"] = "nosniff"
        return response
