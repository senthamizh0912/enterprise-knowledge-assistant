/* Opening animation for Recallix.
   - Plays assets/intro.mp4 once per browser tab, then fades into the app.
   - Skip button and the Escape key end it early.
   - It is skipped for people who asked their system for reduced motion.
   - If the video cannot play (blocked, unsupported, slow), the app opens anyway.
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
    const video = document.getElementById('intro-video');
    const skip = document.getElementById('intro-skip');
    if (!overlay || !video || !skip) return;

    let finished = false;
    function finish() {
      if (finished) return;
      finished = true;
      try { sessionStorage.setItem(SEEN_KEY, '1'); } catch (e) { /* ignore */ }
      overlay.classList.add('intro-done'); // CSS fades it out
      setTimeout(() => overlay.remove(), 700);
    }

    video.addEventListener('ended', finish);
    video.addEventListener('error', finish, true); // errors on <source> elements do not bubble, so capture
    skip.addEventListener('click', finish);
    document.addEventListener('keydown', (e) => { if (e.key === 'Escape') finish(); });

    // Safety nets: never keep someone waiting on a video that does not start.
    const startGuard = setTimeout(finish, 4000);
    video.addEventListener('playing', () => clearTimeout(startGuard), { once: true });
    setTimeout(finish, 8000);

    const started = video.play();
    if (started && started.catch) started.catch(finish);
  });
})();