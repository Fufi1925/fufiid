from django import template

from accounts.account_overview import mask_email

register = template.Library()
register.filter("mask_email", mask_email)
