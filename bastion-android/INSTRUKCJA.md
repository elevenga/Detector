# Bastion – telefon (Android)

## 1. Repozytorium
1. Utwórz nowe repozytorium na GitHubie (najprościej publiczne).
2. Wgraj całą zawartość tego folderu, **razem z ukrytym folderem `.github`**.
   Jeśli `.github` się nie wgra: Add file → Create new file → nazwa `.github/workflows/build.yml` → wklej zawartość pliku.

## 2. Klucz podpisu
Settings → Secrets and variables → Actions → New repository secret:
- `KEYSTORE_BASE64` – cała zawartość pliku `KEYSTORE_BASE64.txt` (z paczki z kluczem)
- `KEYSTORE_PASSWORD` – zawartość pliku `KEYSTORE_PASSWORD.txt`

Paczki z kluczem **nie wrzucaj do repo**. Trzymaj ją u siebie – bez niej aktualizacje w Obtainium przestaną działać.

## 3. Budowanie
Actions → Build APK → Run workflow (albo samo ruszy po wgraniu plików). Po kilku minutach APK pojawi się w Releases.

## 4. Obtainium
Dodaj adres repozytorium i zainstaluj.

## 5. Ustawienie w aplikacji
1. „Włącz usługę ułatwień dostępu” → Bastion → włącz.
   Jeśli przełącznik jest wyszarzony: Ustawienia → Aplikacje → Bastion → ⋮ → „Zezwól na ograniczone ustawienia”.
2. „Włącz administratora urządzenia”.
3. Wpisz liczbę dni (minimum 30) → „Włącz blokadę”.

## Co skanuje
Przeglądarki (każda zainstalowana), social media, aplikacje AI i każdą aplikację, którą sam zainstalujesz.
Po zablokowaniu cofa i pokazuje ekran „Zablokowano”.
Przy włączonej blokadzie nie da się wejść w ustawienia Bastionu (odinstalowanie, wymuszenie zatrzymania, wyłączenie usługi, administrator).

## Ograniczenia
Tryb awaryjny telefonu i ADB z komputera mogą to obejść.
