"""Open a public page in a Browserless-managed browser and print its title.

This is the project's Playwright workflow: instead of launching a local
Chromium it connects to Browserless over the Playwright protocol, so no
browser download is needed on this machine.

Setup (PowerShell, from the repository root):
  python -m venv .venv
  .venv/Scripts/python.exe -m pip install playwright
  $env:BROWSERLESS_TOKEN = "<token from https://browserless.io/account/>"

Run (from oracle-viewer/):
  python tools/browserless_page.py                -> https://example.com
  python tools/browserless_page.py https://...    -> any other page

The token is read from BROWSERLESS_TOKEN only; it is never written to disk.
BROWSERLESS_ENDPOINT is optional and defaults to the SFO region.
"""

import os
import sys

from playwright.sync_api import sync_playwright

ENDPOINT = os.environ.get(
    "BROWSERLESS_ENDPOINT",
    "wss://production-sfo.browserless.io/chromium/playwright",
)
TOKEN_VAR = "BROWSERLESS_TOKEN"
DEFAULT_URL = "https://example.com"
NAV_TIMEOUT = 60_000


def browserless_endpoint(token):
    """The Browserless WebSocket URL; the token travels as ?token=."""
    separator = "&" if "?" in ENDPOINT else "?"
    return "%s%stoken=%s" % (ENDPOINT, separator, token)


def fetch_title(url, token):
    """Load url on Browserless and return (final url, title)."""
    with sync_playwright() as playwright:
        browser = playwright.chromium.connect(browserless_endpoint(token))
        try:
            context = browser.contexts[0] if browser.contexts else browser.new_context()
            page = context.new_page()
            page.goto(url, wait_until="domcontentloaded", timeout=NAV_TIMEOUT)
            return page.url, page.title()
        finally:
            browser.close()


def main():
    token = os.environ.get(TOKEN_VAR, "").strip()
    if not token:
        raise SystemExit("%s is not set; see oracle-viewer/.env.example and the setup notes "
                         "in this file." % TOKEN_VAR)
    url = sys.argv[1] if len(sys.argv) > 1 else DEFAULT_URL
    final_url, title = fetch_title(url, token)
    print("url:   %s" % final_url)
    print("title: %s" % title)
    return 0


if __name__ == "__main__":
    sys.exit(main())
