/* Notiq site: theme switch, binder tabs, download for this system. No requests to anyone. */
(function () {
  var root = document.documentElement;
  var toggle = document.getElementById("themeToggle");
  function theme() {
    return root.getAttribute("data-theme") || (matchMedia("(prefers-color-scheme: dark)").matches ? "dark" : "light");
  }
  if (toggle) {
    var label = function () { toggle.setAttribute("aria-label", theme() === "dark" ? "Switch to light theme" : "Switch to dark theme"); };
    toggle.addEventListener("click", function () {
      var next = theme() === "dark" ? "light" : "dark";
      root.setAttribute("data-theme", next);
      try { localStorage.setItem("notiq-site-theme", next); } catch (e) { /* storage blocked */ }
      label();
    });
    label();
  }

  var tabs = Array.prototype.slice.call(document.querySelectorAll('[role="tab"]'));
  function select(tab) {
    tabs.forEach(function (t) {
      var on = t === tab;
      t.setAttribute("aria-selected", String(on));
      t.tabIndex = on ? 0 : -1;
      document.getElementById(t.getAttribute("aria-controls")).hidden = !on;
    });
  }
  tabs.forEach(function (tab, i) {
    tab.addEventListener("click", function () { select(tab); });
    tab.addEventListener("keydown", function (e) {
      var step = e.key === "ArrowRight" ? 1 : e.key === "ArrowLeft" ? -1 : 0;
      if (!step) return;
      e.preventDefault();
      var next = tabs[(i + step + tabs.length) % tabs.length];
      select(next);
      next.focus();
    });
  });

  var s = (navigator.platform + " " + navigator.userAgent).toLowerCase();
  var os = /android/.test(s) ? "android" : /iphone|ipad|ipod/.test(s) ? null : /win/.test(s) ? "windows"
    : /mac/.test(s) ? "macos" : /linux|x11|cros/.test(s) ? "linux" : null;
  var card = os && document.querySelector('.os[data-os="' + os + '"]');
  if (!card) return;
  card.classList.add("is-you");
  var button = document.getElementById("heroDownload");
  var text = document.getElementById("heroDownloadLabel");
  if (!button || !text) return;
  if (os === "macos") { button.href = "#download"; text.textContent = "Build for macOS"; }
  else if (os === "android") { button.href = card.href; text.textContent = "Download for Android"; }
  else { text.textContent = "Download for " + (os === "windows" ? "Windows" : "Linux"); }
})();
