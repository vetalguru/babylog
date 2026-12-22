// Runs before the page is drawn (a classic script in <head>), so a dark or
// red night screen never flashes light while the app loads. Same rule as
// resolveLook in model.js.
(function () {
  var s = {};
  try { s = JSON.parse(localStorage.getItem("babylog.web") || "{}") || {}; } catch (e) { s = {}; }
  var theme = s.theme || "system";
  var dark = theme === "dark" || (theme !== "light" && matchMedia("(prefers-color-scheme: dark)").matches);
  var root = document.documentElement;
  root.dataset.look = !dark ? "light" : s.red ? "red" : "dark";
  root.dataset.panel = s.panel ? "1" : "0";
})();
