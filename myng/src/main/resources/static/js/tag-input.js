/*
 * Поле ввода тегов «плашками» с подсказками из уже существующих тегов.
 *
 * Использование: MyngTagInput.attach(root) — находит внутри root поле
 * <textarea name="tags"> (или <input name="tags">) и заменяет его на:
 *   - список выбранных тегов-плашек с крестиком;
 *   - строку ввода с подсказками из /catalog/tags/search;
 *   - скрытое поле name="tags" в формате "#tag1, #tag2", который ожидает сервер.
 *
 * Новый тег по-прежнему можно создать, но подсказки помогают выбрать уже
 * существующий, чтобы в базе не появлялись дубликаты вроде #rpg и #role-playing.
 */
(function () {
  // тот же формат, что проверяют сервер (TagService) и ограничение в БД
  const TAG_FORMAT = /^[a-z0-9]+(-[a-z0-9]+)*$/;
  const MAX_TAGS = 10;
  const SUGGESTIONS_LIMIT = 8;

  // Стили компонента. Свои классы, а не Tailwind: main.css собирается только
  // из классов, найденных в шаблонах, и классов из этого файла в нём бы не было
  const STYLES = `
    .myng-tags { position: relative; display: flex; flex-wrap: wrap; align-items: center; gap: .5rem;
      width: 100%; padding: .5rem .75rem; border: 1px solid #e5e7eb; border-radius: .75rem; background: #fff; }
    .myng-tags:focus-within { outline: 2px solid #3b82f6; outline-offset: -1px; }
    .myng-tags__input { flex: 1; min-width: 10rem; padding: .25rem 0; border: 0; outline: none; background: transparent; }
    .myng-tags__input::placeholder { color: #9ca3af; }
    .myng-tags__chip { display: inline-flex; align-items: center; gap: .25rem; padding: .25rem .5rem;
      border-radius: .5rem; background: #eff6ff; color: #1d4ed8; font-size: .875rem; }
    .myng-tags__remove { color: #60a5fa; line-height: 1; font-size: 1rem; }
    .myng-tags__remove:hover { color: #1d4ed8; }
    .myng-tags__dropdown { position: absolute; left: 0; right: 0; top: 100%; margin-top: .25rem; z-index: 60;
      max-height: 14rem; overflow-y: auto; background: #fff; border: 1px solid #e5e7eb; border-radius: .75rem;
      box-shadow: 0 10px 15px -3px rgba(0,0,0,.1); list-style: none; padding: .25rem 0; }
    .myng-tags__option { padding: .5rem 1rem; cursor: pointer; font-size: .875rem; }
    .myng-tags__option:hover, .myng-tags__option--active { background: #eff6ff; color: #1d4ed8; }
    .myng-tags__hint { margin-top: .25rem; font-size: .875rem; color: #9ca3af; }
    .myng-tags__hint--error { color: #ef4444; }
  `;

  function injectStyles() {
    if (document.getElementById("myng-tags-styles")) {
      return;
    }
    const style = document.createElement("style");
    style.id = "myng-tags-styles";
    style.textContent = STYLES;
    document.head.append(style);
  }

  function normalize(raw) {
    return raw.trim().replace(/^#+/, "").trim().toLowerCase().replace(/\s+/g, "-");
  }

  function attach(root) {
    const original = root.querySelector('textarea[name="tags"], input[name="tags"]:not([type="hidden"])');
    if (!original || original.dataset.tagInputAttached) {
      return;
    }

    injectStyles();

    const selected = [];

    const hidden = document.createElement("input");
    hidden.type = "hidden";
    hidden.name = "tags";

    const wrapper = document.createElement("div");
    wrapper.className = "myng-tags";

    const input = document.createElement("input");
    input.type = "text";
    input.autocomplete = "off";
    input.placeholder = "Теги: начните вводить и нажмите Enter";
    input.className = "myng-tags__input";

    const dropdown = document.createElement("ul");
    dropdown.className = "myng-tags__dropdown";
    dropdown.hidden = true;

    const hint = document.createElement("div");
    hint.className = "myng-tags__hint";
    hint.textContent = "Можно выбрать существующий тег из подсказок или создать новый: латинские буквы, цифры и дефис";

    wrapper.append(input, dropdown);
    original.dataset.tagInputAttached = "true";
    original.replaceWith(wrapper);
    wrapper.after(hint);
    wrapper.after(hidden);

    let suggestions = [];
    let activeIndex = -1;
    let searchTimer = null;

    function syncHidden() {
      hidden.value = selected.map((tag) => "#" + tag).join(", ");
      // сервер показывает ошибку тегов через data-error-for="tags" — убираем её при изменении
      hidden.dispatchEvent(new Event("input", { bubbles: true }));
    }

    function showHint(message, isError) {
      hint.textContent = message;
      hint.classList.toggle("myng-tags__hint--error", isError);
    }

    function renderChips() {
      wrapper.querySelectorAll(".myng-tags__chip").forEach((chip) => chip.remove());

      selected.forEach((tag, index) => {
        const chip = document.createElement("span");
        chip.className = "myng-tags__chip";

        const label = document.createElement("span");
        label.textContent = "#" + tag;

        const remove = document.createElement("button");
        remove.type = "button";
        remove.className = "myng-tags__remove";
        remove.setAttribute("aria-label", "Удалить тег " + tag);
        remove.textContent = "×";
        remove.addEventListener("click", () => {
          selected.splice(index, 1);
          renderChips();
          syncHidden();
          input.focus();
        });

        chip.append(label, remove);
        input.before(chip);
      });
    }

    function addTag(raw) {
      const tag = normalize(raw);
      if (!tag) {
        return false;
      }

      if (!TAG_FORMAT.test(tag)) {
        showHint("Тег «" + raw.trim() + "» может содержать только латинские буквы, цифры и дефис между ними", true);
        return false;
      }

      if (selected.includes(tag)) {
        input.value = "";
        return false;
      }

      if (selected.length >= MAX_TAGS) {
        showHint("Можно указать не больше " + MAX_TAGS + " тегов", true);
        return false;
      }

      selected.push(tag);
      input.value = "";
      showHint("Можно выбрать существующий тег из подсказок или создать новый: латинские буквы, цифры и дефис", false);
      renderChips();
      syncHidden();
      return true;
    }

    function hideDropdown() {
      dropdown.hidden = true;
      activeIndex = -1;
    }

    function renderDropdown() {
      dropdown.replaceChildren();

      const query = normalize(input.value);
      const items = suggestions.filter((tag) => !selected.includes(tag)).slice(0, SUGGESTIONS_LIMIT);

      // предлагаем создать новый тег, если такого ещё нет
      if (query && TAG_FORMAT.test(query) && !items.includes(query) && !selected.includes(query)) {
        items.push(query);
      }

      if (items.length === 0) {
        hideDropdown();
        return;
      }

      items.forEach((tag, index) => {
        const item = document.createElement("li");
        const isNew = !suggestions.includes(tag);

        item.className = "myng-tags__option" + (index === activeIndex ? " myng-tags__option--active" : "");
        item.textContent = isNew ? "Создать тег #" + tag : "#" + tag;

        // mousedown, а не click: иначе поле потеряет фокус и список закроется раньше выбора
        item.addEventListener("mousedown", (event) => {
          event.preventDefault();
          addTag(tag);
          loadSuggestions();
        });

        dropdown.append(item);
      });

      dropdown.hidden = false;
    }

    async function loadSuggestions() {
      const query = normalize(input.value);

      try {
        const response = await fetch("/catalog/tags/search?query=" + encodeURIComponent(query));
        suggestions = response.ok ? await response.json() : [];
      } catch (e) {
        suggestions = [];
      }

      activeIndex = -1;
      renderDropdown();
    }

    input.addEventListener("input", () => {
      clearTimeout(searchTimer);
      searchTimer = setTimeout(loadSuggestions, 200);
    });

    // при фокусе на пустом поле показываем существующие теги
    input.addEventListener("focus", loadSuggestions);
    input.addEventListener("blur", () => setTimeout(hideDropdown, 100));

    input.addEventListener("keydown", (event) => {
      const items = dropdown.querySelectorAll("li");

      if (event.key === "ArrowDown" && items.length) {
        event.preventDefault();
        activeIndex = (activeIndex + 1) % items.length;
        renderDropdown();
      } else if (event.key === "ArrowUp" && items.length) {
        event.preventDefault();
        activeIndex = (activeIndex - 1 + items.length) % items.length;
        renderDropdown();
      } else if (event.key === "Enter" || event.key === "," || event.key === "Tab") {
        if (event.key === "Tab" && !input.value.trim()) {
          return; // обычный переход к следующему полю
        }

        // Enter не должен отправлять форму
        event.preventDefault();

        if (activeIndex >= 0 && items[activeIndex]) {
          items[activeIndex].dispatchEvent(new MouseEvent("mousedown"));
        } else if (addTag(input.value)) {
          loadSuggestions();
        }
      } else if (event.key === "Backspace" && !input.value && selected.length) {
        selected.pop();
        renderChips();
        syncHidden();
      } else if (event.key === "Escape") {
        hideDropdown();
      }
    });

    // вставка списка тегов через запятую
    input.addEventListener("paste", (event) => {
      const text = event.clipboardData?.getData("text") ?? "";
      if (text.includes(",")) {
        event.preventDefault();
        text.split(",").forEach(addTag);
      }
    });

    wrapper.addEventListener("click", (event) => {
      if (event.target === wrapper) {
        input.focus();
      }
    });

    syncHidden();
  }

  window.MyngTagInput = { attach };
})();
