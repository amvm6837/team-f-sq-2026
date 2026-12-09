"""Page Objects: la mecánica de la interfaz (ids, XPath, esperas), separada de la intención de los tests.

Igual que en Lab 3 §5.1, ningún test usa un selector: si la UI cambia un data-testid, se edita solo este
archivo. Todas las esperas son sobre condiciones observables (un elemento, un texto, una URL), nunca un
tiempo fijo. El experimento E2.2 cambia `_settle` para mostrar qué pasa sin ellas.

Selectores tomados de la propia Admin Console (data-testid) y confirmados con un sondeo contra el
sistema desplegado (bitacora/2026-12-07-req00-a-req06.md).
"""
import os
import time
from urllib.parse import urlparse

from selenium.common.exceptions import (ElementClickInterceptedException, NoSuchElementException,
                                        StaleElementReferenceException, TimeoutException, WebDriverException)
from selenium.webdriver.common.by import By
from selenium.webdriver.common.keys import Keys
from selenium.webdriver.support import expected_conditions as EC
from selenium.webdriver.support.ui import WebDriverWait

WAIT = 20  # s: tope de cada espera; se sale antes en cuanto la condición se cumple


def _testid(value):
    return By.CSS_SELECTOR, f"[data-testid='{value}']"


class _Page:
    def __init__(self, driver, base_url):
        self.driver, self.url = driver, base_url
        self.wait = WebDriverWait(driver, timeout=WAIT)

    def _visible(self, locator):
        return self.wait.until(EC.visibility_of_element_located(locator))

    def _click(self, locator):
        """Clic sobre un elemento localizado de nuevo en cada intento: la UI de React re-renderiza las
        tablas y un nodo obtenido antes puede ya no pertenecer al documento (se vio en U4, ver bitácora)."""
        def attempt(driver):
            try:
                element = driver.find_element(*locator)
                if not (element.is_displayed() and element.is_enabled()):
                    return False
                element.click()
                return True
            except (StaleElementReferenceException, NoSuchElementException, ElementClickInterceptedException):
                return False
            except WebDriverException as error:
                if "does not belong to the document" in str(error):
                    return False
                raise
        self.wait.until(attempt)

    def _type(self, locator, text):
        field = self._visible(locator)
        field.clear()
        field.send_keys(text)

    def _settle(self, condition):
        """Espera a que el sistema muestre el efecto de una acción (E2.2 la reemplaza)."""
        mode = os.environ.get("E22_WAIT", "")
        if mode == "none":                 # E2.2a: leer la página sin esperar al sistema
            return
        if mode.startswith("sleep"):       # E2.2b: un tiempo fijo en lugar de una condición
            time.sleep(float(mode[5:] or 1))
            return
        self.wait.until(condition)


# --- Administrador: Admin Console --------------------------------------------------------------------

class AdminConsole(_Page):
    """Admin Console del realm master, administrando el realm bajo prueba."""

    def __init__(self, driver, base_url, realm):
        super().__init__(driver, base_url)
        self.realm = realm

    def login(self, username, password):
        self.driver.get(f"{self.url}/admin/master/console/#/{self.realm}/organizations")
        console = _testid("nav-item-organizations")
        self.wait.until(lambda d: d.find_elements(By.ID, "username") or d.find_elements(*console))
        if self.driver.find_elements(By.ID, "username"):       # si la sesión del admin sigue viva, no hay formulario
            self._type((By.ID, "username"), username)
            self._type((By.ID, "password"), password)
            self._click((By.ID, "kc-login"))
        self._visible(console)
        return OrganizationsPage(self.driver, self.url, self.realm)


class OrganizationsPage(_Page):
    SEARCH = (By.CSS_SELECTOR, "input[placeholder='Search for organization']")

    def __init__(self, driver, base_url, realm):
        super().__init__(driver, base_url)
        self.realm = realm

    def open(self):
        self.driver.get(f"{self.url}/admin/master/console/#/{self.realm}/organizations")
        self.wait.until(EC.presence_of_element_located(
            (By.CSS_SELECTOR, "[data-testid=addOrganization],[data-testid=no-organizations-empty-action]")))
        return self

    def create(self, name, domains=(), description=""):
        """Llena el formulario de alta y guarda. Devuelve el texto de la notificación."""
        self.open()
        self._click((By.CSS_SELECTOR, "[data-testid=addOrganization],[data-testid=no-organizations-empty-action]"))
        self._type(_testid("name"), name)
        for index, domain in enumerate(domains):
            if index:
                self._click(_testid("domains-addValue"))
            self._type(_testid(f"domains{index}"), domain)
        if description:
            self._type(_testid("description"), description)
        self._click(_testid("save"))
        return self.notification()

    def notification(self):
        return self._visible(_testid("last-alert")).text

    def row(self, name):
        """Busca la organización y devuelve el texto de su fila, o None si no aparece."""
        self.open()
        box = self._visible(self.SEARCH)
        box.clear()
        box.send_keys(name, Keys.ENTER)
        try:
            link = WebDriverWait(self.driver, 5).until(EC.visibility_of_element_located((By.PARTIAL_LINK_TEXT, name)))
        except TimeoutException:
            return None
        return link.find_element(By.XPATH, "./ancestor::tr").text

    def open_org(self, name):
        assert self.row(name) is not None, f"la organización {name} no aparece en la lista"
        self._click((By.PARTIAL_LINK_TEXT, name))   # el enlace incluye la marca "Disabled"
        self._visible(_testid("organization-tabs"))
        return OrganizationPage(self.driver, self.url, name)


class OrganizationPage(_Page):
    def __init__(self, driver, base_url, name):
        super().__init__(driver, base_url)
        self.name = name

    # --- Habilitada / deshabilitada (FR-13)
    def _switch(self):
        return self.driver.find_element(*_testid(f"{self.name}-switch"))

    def is_enabled(self):
        return self._switch().is_selected()

    def set_enabled(self, enabled):
        if self.is_enabled() != enabled:
            self.driver.execute_script("arguments[0].click()", self._switch())
            dialogs = self.driver.find_elements(By.CSS_SELECTOR, "[role=dialog] [data-testid=confirm]")
            if dialogs:
                dialogs[0].click()
            self._settle(lambda _: self.is_enabled() == enabled)
        return self.notification()

    def notification(self):
        return self._visible(_testid("last-alert")).text

    # --- Miembros (FR-07)
    def members_tab(self):
        self._click(_testid("membersTab"))
        self._click(_testid("organization-members-tab"))
        return self

    def add_realm_user(self, username):
        self.members_tab()
        self._click((By.XPATH, "//button[normalize-space()='Add realm user' or normalize-space()='Add member']"))
        menu = self.driver.find_elements(By.XPATH, "//*[@role='menuitem'][normalize-space()='Add realm user']")
        if menu:
            menu[0].click()
        search = self._visible((By.CSS_SELECTOR, "[role=dialog] input[placeholder='Search user']"))
        search.send_keys(username, Keys.ENTER)
        rows = (By.CSS_SELECTOR, "[role=dialog] tbody tr")
        self.wait.until(lambda d: (lambda found: len(found) == 1 and username in found[0].text)(d.find_elements(*rows)))
        self._click((By.XPATH, f"//*[@role='dialog']//tbody//tr[.//*[normalize-space()='{username}']]//input[@type='checkbox']"))
        self._click((By.XPATH, "//*[@role='dialog']//button[normalize-space()='Add']"))
        return self.notification()

    def members(self):
        self.members_tab()
        self.wait.until(EC.presence_of_element_located(
            (By.CSS_SELECTOR, "[data-testid=empty-state], table tbody tr")))
        return [row.text for row in self.driver.find_elements(By.CSS_SELECTOR, "table tbody tr")]

    # --- Invitaciones (FR-10, FR-11)
    def invitations_tab(self):
        self._click(_testid("membersTab"))
        self._click(_testid("organization-invitations-tab"))
        return self

    def invite(self, email, first_name="", last_name=""):
        self.invitations_tab()
        self._click((By.XPATH, "//button[@data-testid='invite-new-user-empty-action' or normalize-space()='Invite member']"))
        menu = self.driver.find_elements(By.XPATH, "//*[@role='menuitem'][normalize-space()='Invite new user']")
        if menu:
            menu[0].click()
        self._type((By.CSS_SELECTOR, "[role=dialog] [name=email]"), email)
        if first_name:
            self._type((By.CSS_SELECTOR, "[role=dialog] [name=firstName]"), first_name)
            self._type((By.CSS_SELECTOR, "[role=dialog] [name=lastName]"), last_name)
        self._click((By.CSS_SELECTOR, "[role=dialog] [data-testid=save]"))
        return self.notification()

    def invitations(self):
        self.invitations_tab()
        self.wait.until(EC.presence_of_element_located(
            (By.CSS_SELECTOR, "[data-testid=empty-state]:not([hidden]), table tbody tr")))
        return [row.text for row in self.driver.find_elements(By.CSS_SELECTOR, "table tbody tr")]

    # --- Eliminar (FR-14)
    def delete(self):
        self._click(_testid("action-dropdown"))
        self._click((By.XPATH, "//*[@role='menuitem'][normalize-space()='Delete']"))
        self._click(_testid("confirm"))
        return self.notification()


# --- Usuario final: páginas de login, registro y cuenta del realm -----------------------------------

class RealmLogin(_Page):
    """Login del usuario final en la consola de cuenta del realm (login en dos pasos: Organizations)."""

    # errores en el formulario (input-error*, alerta) o página de error ("We are sorry...": kc-error-message)
    ERROR = (By.CSS_SELECTOR, "[id^=input-error], .pf-v5-c-alert__title, .alert-error, #kc-error-message")

    def __init__(self, driver, base_url, realm):
        super().__init__(driver, base_url)
        self.realm = realm

    def _in_account_console(self):
        path = urlparse(self.driver.current_url).path            # la ruta, no el redirect_uri de la query
        return path.startswith(f"/realms/{self.realm}/account") and not self.driver.find_elements(By.ID, "kc-login")

    def _submit(self):
        button = self._visible((By.ID, "kc-login"))
        button.click()
        self._settle(EC.staleness_of(button))                      # el sistema respondió: la página cambió
        self._settle(lambda d: self._in_account_console() or d.find_elements(By.ID, "kc-login")
                     or d.find_elements(*self.ERROR))

    def login(self, username, password):
        """Devuelve (entró, mensaje): entró=True solo si llegó a la consola de cuenta del realm."""
        self.driver.delete_all_cookies()
        self.driver.get(f"{self.url}/realms/{self.realm}/account")
        self._type((By.ID, "username"), username)
        if not self.driver.find_elements(By.ID, "password"):
            self._submit()                                         # primer paso: identidad
        if self.driver.find_elements(By.ID, "password"):
            self._type((By.ID, "password"), password)
            self._submit()                                         # segundo paso: credencial
        errors = [e.text for e in self.driver.find_elements(*self.ERROR) if e.text.strip()]
        return self._in_account_console(), " ".join(errors)


class InvitationLink(_Page):
    """Lo que ve la persona invitada al seguir el enlace del correo."""

    def open(self, link):
        self.driver.delete_all_cookies()
        self.driver.get(link)
        self.wait.until(lambda d: d.find_elements(By.ID, "kc-register-form") or d.find_elements(By.ID, "kc-page-title")
                        or d.find_elements(By.CSS_SELECTOR, "h1"))
        return self

    def shows_registration(self):
        return bool(self.driver.find_elements(By.ID, "password-confirm"))

    def email_field(self):
        field = self.driver.find_element(By.ID, "email")
        return field.get_attribute("value"), not field.is_enabled() or field.get_attribute("readonly") is not None

    ERRORS = (By.CSS_SELECTOR, "[id^=input-error], .pf-v5-c-alert__title, .alert-error")

    def change_email(self, email):
        self._type((By.ID, "email"), email)

    def submit_registration(self, username, password, first_name="Invitada", last_name="Prueba"):
        self._type((By.ID, "username"), username)
        self._type((By.ID, "password"), password)
        self._type((By.ID, "password-confirm"), password)
        self._type((By.ID, "firstName"), first_name)
        self._type((By.ID, "lastName"), last_name)
        form = self.driver.find_element(By.ID, "kc-register-form")
        self._click((By.CSS_SELECTOR, "#kc-register-form [type=submit]"))
        self._settle(EC.staleness_of(form))      # el sistema respondió: la página se reemplazó

    def register(self, username, password, first_name="Invitada", last_name="Prueba"):
        self.submit_registration(username, password, first_name, last_name)
        self._settle(lambda d: "login-actions" not in d.current_url and "/account" in d.current_url)
        return self.driver.current_url

    def errors(self):
        return [e.text for e in self.driver.find_elements(*self.ERRORS) if e.text.strip()]

    def message(self):
        return self.driver.find_element(By.TAG_NAME, "body").text


    def confirmation_message(self):
        return self._visible((By.ID, "kc-info-message")).text

    def confirm_membership(self):
        confirmation = self._visible((By.ID, "kc-info-message"))
        self._click((By.CSS_SELECTOR, "#kc-info-message #proceedWithAction"))
        self._settle(EC.staleness_of(confirmation))
