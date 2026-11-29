"""Run against an isolated local J-LAS database with Python Playwright installed.

Set JLAS_E2E_BASE_URL, JLAS_E2E_BROWSER, JLAS_E2E_EMAIL and JLAS_E2E_PASSWORD,
then run: python src/test/browser/test_report5_flashcard_editor.py -v
"""

import os
from pathlib import Path
import re
import unittest
from urllib.parse import urlsplit

from playwright.sync_api import TimeoutError as PlaywrightTimeoutError, expect, sync_playwright


EDITOR = "/flashcard/editor.html"
LIBRARY = "/flashcard/library.html"
DRAFTS = "/api/flashcards/drafts"
SETS = "/api/flashcards"


def env(name):
    value = os.environ.get(name)
    if not value:
        raise RuntimeError(f"Set {name} before running this browser suite.")
    return value


def path_of(request):
    return urlsplit(request.url).path


class Report5FlashcardEditor(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.base_url = env("JLAS_E2E_BASE_URL").rstrip("/")
        origin = urlsplit(cls.base_url)
        if (origin.scheme != "http" or origin.hostname not in {"127.0.0.1", "localhost", "::1"}
                or origin.username or origin.password or origin.path or origin.query or origin.fragment):
            raise RuntimeError("JLAS_E2E_BASE_URL must be a loopback HTTP origin.")
        chrome = Path(env("JLAS_E2E_BROWSER"))
        if not chrome.is_file():
            raise RuntimeError("JLAS_E2E_BROWSER must point to a Chromium executable.")
        email = env("JLAS_E2E_EMAIL")
        password = env("JLAS_E2E_PASSWORD")

        playwright = sync_playwright().start()
        cls.addClassCleanup(playwright.stop)
        browser = playwright.chromium.launch(executable_path=chrome, headless=True, args=[
            "--disable-background-networking",
            "--host-resolver-rules=MAP * ~NOTFOUND, EXCLUDE localhost, EXCLUDE 127.0.0.1",
        ])
        cls.addClassCleanup(browser.close)
        cls.context = browser.new_context(base_url=cls.base_url, locale="vi-VN", service_workers="block")
        cls.addClassCleanup(cls.context.close)

        def local_only(route):
            target = urlsplit(route.request.url)
            if (target.scheme, target.netloc) == (origin.scheme, origin.netloc):
                route.continue_()
            else:
                route.abort()

        cls.context.route("**/*", local_only)
        cls.context.route_web_socket("**/*", lambda socket: socket.close())
        page = cls.context.new_page()
        try:
            page.goto("/login", wait_until="domcontentloaded")
            page.locator("#email").fill(email)
            page.locator("#password").fill(password)
            with page.expect_response(lambda r: path_of(r) == "/api/auth/login" and r.request.method == "POST") as login:
                page.locator("#submitBtn").click()
            if not login.value.ok:
                raise RuntimeError(f"Dedicated test account login returned HTTP {login.value.status}.")
            page.wait_for_url(lambda url: urlsplit(url).path != "/login", wait_until="commit")
            page.goto(EDITOR, wait_until="domcontentloaded")
            expect(page.locator("#card-front-0")).to_be_visible()
            skip = page.get_by_role("button", name="Bỏ qua", exact=True)
            try:
                skip.wait_for(state="visible", timeout=1500)
            except PlaywrightTimeoutError:
                pass  # The guide is optional.
            else:
                skip.click()
        finally:
            page.close()

    def setUp(self):
        self.page = self.context.new_page()
        self.page.set_default_timeout(7000)
        self.addCleanup(self.page.close)
        self.created = []
        self.creates = []
        self.page.on("request", self._track_create)
        self.addCleanup(self._delete_created_sets)
        self.page.goto(EDITOR, wait_until="domcontentloaded")
        expect(self.page.locator("#card-front-0")).to_be_visible()

    def _track_create(self, request):
        if request.method == "POST" and path_of(request) in {DRAFTS, SETS}:
            self.creates.append(request)

    def _delete_created_sets(self):
        for request in self.creates:
            response = request.response()
            if response and response.ok:
                self.created.append(int(response.json()["data"]["id"]))
        if not self.created:
            return
        self.page.goto(f"{LIBRARY}?tab=my", wait_until="domcontentloaded")
        for set_id in set(self.created):
            entry = self.page.locator(f'.lib-card[data-set-id="{set_id}"][data-set-owned="true"]')
            entry.click(button="right")
            self.page.get_by_role("menuitem", name="Xóa bộ thẻ", exact=True).click()
            with self.page.expect_response(lambda r: path_of(r) == f"{SETS}/{set_id}" and r.request.method == "DELETE") as deleted:
                self.page.locator("#confirm-delete-set").click()
            self.assertTrue(deleted.value.ok, f"Cleanup of fixture {set_id} returned HTTP {deleted.value.status}")
            expect(entry).to_have_count(0)

    def toast(self):
        toast = self.page.locator("#toast.is-show")
        expect(toast).to_be_visible()
        return toast

    def import_text(self, text):
        self.page.locator("#btn-import").click()
        expect(self.page.locator("#import-modal")).to_be_visible()
        self.page.locator("#import-text").fill(text)
        self.page.locator("#btn-apply-import").click()

    def fill_card(self, row, fields):
        for field, value in fields.items():
            self.page.locator(f"#card-{field}-{row}").fill(value)

    def assert_ai_skipped(self, fields, message):
        self.fill_card(0, fields)
        ai_requests = []

        def watch_ai(request):
            url_path = path_of(request)
            if request.method == "POST" and url_path.startswith((f"{SETS}/cards/", "/api/ai/")):
                ai_requests.append(url_path)

        self.page.on("request", watch_ai)
        self.page.get_by_role("button", name="AI điền", exact=True).click()
        expect(self.toast()).to_have_text(message)
        expect(self.page.locator("#sakura-ai-progress-modal")).to_have_count(0)
        expect(self.page.get_by_text("AI đang phân tích...", exact=False)).to_have_count(0)
        for field, value in fields.items():
            expect(self.page.locator(f"#card-{field}-0")).to_have_value(value)
        self.assertEqual(ai_requests, [])
        expect(self.page.locator("#draft-save-status")).to_have_text("Đã lưu bản nháp")
        self.assertEqual(ai_requests, [])

    def save_private_set(self, title, cards):
        expect(self.page.locator("#set-visibility")).to_have_value("PRIVATE")
        self.page.locator("#set-title").fill(title)
        for row, fields in enumerate(cards):
            if row:
                self.page.locator("#btn-add-card-bottom").click()
            self.fill_card(row, fields)
        expect(self.page.locator("#draft-save-status")).to_have_text("Đã lưu bản nháp")
        set_id = int(urlsplit(self.page.url).query.removeprefix("id="))
        with self.page.expect_response(lambda r: path_of(r) == f"{SETS}/{set_id}" and r.request.method == "PUT") as saved:
            self.page.locator("#btn-save").click()
        self.assertTrue(saved.value.ok, f"Save returned HTTP {saved.value.status}")
        expect(self.toast()).to_have_text("Đã lưu")
        self.page.wait_for_url(LIBRARY, wait_until="domcontentloaded")
        self.page.locator('[data-sidebar-tab="my"]').click()
        entry = self.page.locator(f'.lib-card[data-set-id="{set_id}"]')
        expect(entry.get_by_role("link", name=title, exact=True)).to_be_visible()
        expect(entry.locator(".lib-card__count")).to_have_text(f"{len(cards)} từ")
        expect(entry).to_have_attribute("data-set-visibility", "PRIVATE")
        expect(entry).to_have_attribute("data-set-draft", "false")
        return entry, saved.value.json()["data"]

    def test_FE_15_TC_01(self):
        """FE-15 TC-01: create and list a private set with the workbook's three cards."""
        entry, _ = self.save_private_set("Từ vựng N5 · Bài 1", [
            {"front": "山", "reading": "やま", "meaning": "núi"},
            {"front": "川", "reading": "かわ", "meaning": "sông"},
            {"front": "火", "reading": "ひ", "meaning": "lửa"},
        ])
        expect(entry.get_by_text("Riêng tư", exact=True)).to_be_visible()

    def test_FE_15_TC_05(self):
        """FE-15 TC-05: missing meaning prevents saving a complete set."""
        self.page.locator("#set-title").fill("Thiếu nghĩa")
        self.fill_card(0, {"front": "日本", "reading": "にほん"})
        expect(self.page.locator("#draft-save-status")).to_have_text("Đã lưu bản nháp")
        save_requests = []

        def watch_save(request):
            if request.method in {"POST", "PUT"} and re.fullmatch(fr"{SETS}(?:/[0-9]+)?", path_of(request)):
                save_requests.append(path_of(request))

        self.page.on("request", watch_save)
        self.page.locator("#btn-save").click()
        expect(self.toast()).to_have_text("Mỗi thẻ cần có từ vựng và nghĩa")
        expect(self.page.locator("#card-meaning-0.is-invalid")).to_be_visible()
        self.assertEqual(urlsplit(self.page.url).path, EDITOR)
        self.assertEqual(save_requests, [])

    def test_FE_15_TC_06(self):
        """FE-15 TC-06: save a kana card without an optional reading."""
        _, saved = self.save_private_set("Đồ uống", [{"front": "コーヒー", "meaning": "Cà phê"}])
        self.assertEqual(len(saved["cards"]), 1)
        card = saved["cards"][0]
        self.assertEqual((card["front"], card["meaning"], card.get("reading") or ""), ("コーヒー", "Cà phê", ""))

    def test_FE_18_TC_03(self):
        """FE-18 TC-03: reject invalid text with the workbook's exact message."""
        self.import_text("hello world")
        expect(self.page.locator("#import-preview-count")).to_have_text("0 thẻ · 1 dòng không nhận ra")
        expect(self.page.locator("#import-modal")).to_be_visible()
        expect(self.page.locator("#card-list .edit-card")).to_have_count(1)
        for field in ("front", "reading", "meaning", "hanviet"):
            expect(self.page.locator(f"#card-{field}-0")).to_have_value("")
        self.assertEqual(self.creates, [])
        expect(self.toast()).to_have_text(
            "Không có dòng hợp lệ. Dán 2–3 cột Excel hoặc dùng mẫu Từ : Nghĩa (có thể thêm cách đọc và Hán Việt)",
            timeout=1500,
        )

    def test_FE_18_TC_05(self):
        """FE-18 TC-05: import a kana word without a reading or Hán Việt."""
        self.import_text("コーヒー : Cà phê")
        expect(self.page.locator("#import-modal")).to_be_hidden()
        expect(self.page.locator("#card-list .edit-card")).to_have_count(1)
        expect(self.page.locator("#card-front-0")).to_have_value("コーヒー")
        expect(self.page.locator("#card-meaning-0")).to_have_value("Cà phê")
        expect(self.page.locator("#card-hanviet-0")).to_have_value("")
        expect(self.page.locator("#draft-save-status")).to_have_text("Đã lưu bản nháp")

    def test_FE_19_TC_03(self):
        """FE-19 TC-03: AI fill does not start while the word is blank."""
        self.assert_ai_skipped({"front": "", "meaning": "học sinh"}, "Cần nhập từ vựng ở mặt trước.")

    def test_FE_19_TC_04(self):
        """FE-19 TC-04: AI fill does not alter a complete card or call the API."""
        self.assert_ai_skipped(
            {"front": "水", "reading": "みず", "meaning": "nước", "hanviet": "THỦY"},
            "Thẻ đã đủ thông tin, không cần AI điền.",
        )


if __name__ == "__main__":
    unittest.main()
