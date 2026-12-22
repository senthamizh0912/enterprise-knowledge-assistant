/* Opening animation for Recallix.
   - Plays a CSS animation (see styles.css) once per browser tab, then fades into the app.
   - Skip button and the Escape key end it early.
   - It is skipped for people who asked their system for reduced motion.
   - While it plays, one quick request wakes the free-tier server so it is ready sooner. */
(() => {
  'use strict';

  const SEEN_KEY = 'ka_intro_seen';
  const root = document.documentElement;
  const reduceMotion = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;

  // no-cors: we do not need to read the answer, we only want the server to start.
  const base = (window.APP_CONFIG && window.APP_CONFIG.API_BASE) || '';
  fetch(base + '/actuator/health', { mode: 'no-cors', cache: 'no-store' }).catch(() => {});

  let seen = false;
  try { seen = sessionStorage.getItem(SEEN_KEY) === '1'; } catch (e) { /* storage blocked: just play it */ }

  if (seen || reduceMotion) {
    root.classList.add('intro-off'); // hides the overlay before the first paint
    return;
  }

  document.addEventListener('DOMContentLoaded', () => {
    const overlay = document.getElementById('intro');
    const skip = document.getElementById('intro-skip');
    if (!overlay || !skip) return;

    let finished = false;
    function finish() {
      if (finished) return;
      finished = true;
      try { sessionStorage.setItem(SEEN_KEY, '1'); } catch (e) { /* ignore */ }
      overlay.classList.add('intro-done'); // CSS fades it out
      setTimeout(() => overlay.remove(), 700);
    }

    skip.addEventListener('click', finish);
    document.addEventListener('keydown', (e) => { if (e.key === 'Escape') finish(); });
    setTimeout(finish, 3400); // matches the length of the CSS animation
  });
})();