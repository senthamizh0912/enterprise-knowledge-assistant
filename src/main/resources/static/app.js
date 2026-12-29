/* Knowledge Assistant: plain JavaScript front end for the Spring Boot API.

   Security notes:
   - Everything that comes from the server or from the AI model is inserted with textContent,
     never innerHTML, so text inside a document or an answer cannot inject HTML or scripts.
   - The login token is kept in localStorage so the user stays signed in after closing the tab,
     until the token expires or they sign out. Any injected script could read it, which is one
     more reason for the rule above and for the Content-Security-Policy in index.html.
   - The browser's built-in EventSource cannot send POST requests or an Authorization header,
     so streaming reads the response body with fetch() and parses the events by hand. */
(() => {
  'use strict';

  const API = ((window.APP_CONFIG && window.APP_CONFIG.API_BASE) || '') + '/api/v1';
  const TOKEN_KEY = 'ka_token';
  const MAX_FILE_BYTES = 10 * 1024 * 1024;
  const MAX_QUESTION = 1000;
  const ALLOWED_EXT = ['pdf', 'txt', 'md'];
  const HISTORY_PAGE_SIZE = 20;
  const SLOW_REQUEST_MS = 1500;

  // A made-up policy so visitors can try the app without a file of their own.
  const SAMPLE_TITLE = 'Sample Store Return Policy';
  const SAMPLE_TEXT = [
    'Maple Lane Store Return Policy (fictional sample document)',
    '',
    'Return window',
    'Most items can be returned within 30 days of delivery. Electronics must be returned within 15 days.',
    '',
    'Refund timelines',
    'Credit card refunds take 3 to 5 business days.',
    'Debit card refunds take 7 to 10 business days.',
    'Store credit is added immediately.',
    '',
    'Fees',
    'Opened electronics have a 10 percent restocking fee. Return shipping is free for damaged items and costs 99 rupees otherwise.',
    '',
    'Exceptions',
    'Gift cards and Final Sale items cannot be returned. A Final Sale item that arrives damaged can still be replaced.',
  ].join('\n');
  const LONG_WAIT_MS = 8000;
  const VIEWS = ['chat', 'documents', 'history'];
  const NETWORK_MESSAGE = 'Cannot reach the server. Check your connection and try again.';

  const $ = (id) => document.getElementById(id);

  const state = {
    token: null,
    user: null,
    documents: null, // null means "not loaded yet"
    historyPage: 0,
    historyDone: false,
    streamAbort: null,
  };

  // ---------------------------------------------------------------- helpers

  function loadToken() {
    try { return localStorage.getItem(TOKEN_KEY); } catch (e) { return null; }
  }

  function saveToken(token) {
    try { localStorage.setItem(TOKEN_KEY, token); } catch (e) { /* storage may be blocked */ }
  }

  function clearToken() {
    try { localStorage.removeItem(TOKEN_KEY); } catch (e) { /* storage may be blocked */ }
  }

  // Builds an element. Text always goes through textContent.
  function el(tag, options = {}, ...children) {
    const node = document.createElement(tag);
    if (options.className) node.className = options.className;
    if (options.text !== undefined) node.textContent = options.text;
    if (options.attrs) {
      for (const [name, value] of Object.entries(options.attrs)) node.setAttribute(name, value);
    }
    if (options.on) {
      for (const [name, handler] of Object.entries(options.on)) node.addEventListener(name, handler);
    }
    for (const child of children) {
      if (child) node.append(child);
    }
    return node;
  }

  class ApiError extends Error {
    constructor(status, message, errors = [], retryAfter = null) {
      super(message);
      this.status = status;
      this.errors = errors;
      this.retryAfter = retryAfter;
      this.handled = false; // true once the user has already been told (for example, session expired)
    }
  }

  // Successful API replies look like { success, message, data }. Some may not have "data".
  function unwrap(body) {
    return body && typeof body === 'object' && 'data' in body ? body.data : body;
  }

  function formatError(error) {
    if (!error) return 'Something went wrong.';
    const details = Array.isArray(error.errors) && error.errors.length
      ? ': ' + error.errors.map((e) => `${e.field}: ${e.message}`).join('; ')
      : '';
    return `${error.message || 'Something went wrong.'}${details}`;
  }

  function formatBytes(bytes) {
    if (typeof bytes !== 'number') return '—';
    if (bytes < 1024) return `${bytes} B`;
    if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
    return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
  }

  function formatDate(value) {
    if (!value) return '—';
    const date = new Date(value);
    return Number.isNaN(date.getTime()) ? '—' : date.toLocaleString();
  }

  function docId(doc) {
    return doc.id ?? doc.documentId;
  }

  function toast(message, kind = 'info') {
    const node = el('div', {
      className: `toast toast-${kind}`,
      text: message,
      attrs: { role: kind === 'error' ? 'alert' : 'status' },
    });
    $('toasts').append(node);
    setTimeout(() => node.remove(), kind === 'error' ? 7000 : 4000);
  }

  function reportError(error) {
    if (!error || error.name === 'AbortError' || error.handled) return;
    toast(formatError(error), 'error');
  }

  // ---------------------------------------------------------------- network

  // Shows a thin progress bar when a request takes more than a moment.
  let slowRequests = 0;
  async function withProgress(run) {
    let shown = false;
    const timer = setTimeout(() => {
      shown = true;
      slowRequests += 1;
      $('progress').hidden = false;
    }, SLOW_REQUEST_MS);
    try {
      return await run();
    } finally {
      clearTimeout(timer);
      if (shown) slowRequests -= 1;
      if (slowRequests === 0) $('progress').hidden = true;
    }
  }

  // ---------------------------------------------------------------- loading screen

  let loaderTimer = null;

  function showLoader(message) {
    clearTimeout(loaderTimer);
    $('loader-text').textContent = message;
    $('loader').classList.remove('loader-done');
    // The first visit after a quiet period takes longer, so reassure the user.
    loaderTimer = setTimeout(() => {
      $('loader-text').textContent = 'Almost there. The first visit takes a little longer…';
    }, LONG_WAIT_MS);
  }

  function hideLoader() {
    clearTimeout(loaderTimer);
    $('loader').classList.add('loader-done');
  }

  async function toApiError(response, authenticated) {
    let body = null;
    try { body = await response.json(); } catch (e) { /* the reply was not JSON */ }

    const retryAfter = response.headers.get('Retry-After');
    let message = (body && body.message) || `Request failed (HTTP ${response.status})`;
    if (response.status === 429) {
      message = `Too many requests. Please try again in ${retryAfter || 'a few'} seconds.`;
    }

    const error = new ApiError(response.status, message, (body && body.errors) || [], retryAfter);
    if (response.status === 401 && authenticated) {
      error.handled = true;
      signOut('Session expired. Please sign in again.');
    }
    return error;
  }

  async function api(path, { method = 'GET', json, body, auth = true, wake = true, signal } = {}) {
    const headers = { Accept: 'application/json' };
    if (auth && state.token) headers.Authorization = `Bearer ${state.token}`;

    let payload = body; // FormData is sent as is, the browser adds the multipart boundary
    if (json !== undefined) {
      headers['Content-Type'] = 'application/json';
      payload = JSON.stringify(json);
    }

    const send = () => fetch(API + path, { method, headers, body: payload, signal });

    let response;
    try {
      response = wake ? await withProgress(send) : await send();
    } catch (error) {
      if (error && error.name === 'AbortError') throw error;
      throw new ApiError(0, NETWORK_MESSAGE);
    }

    if (!response.ok) throw await toApiError(response, auth);
    if (response.status === 204) return null;
    try { return await response.json(); } catch (e) { return null; }
  }

  // ---------------------------------------------------------------- session

    async function loadUser() {
      const body = await api('/users/me');
      state.user = unwrap(body) || {};
      $('user-email').textContent = state.user.email || '';
      $('user-role').textContent = state.user.role || 'USER';
      $('user-avatar').textContent = (state.user.fullName || state.user.email || '?').trim().charAt(0).toUpperCase();
    }

  async function doLogin(email, password) {
    const body = await api('/auth/login', { method: 'POST', json: { email, password }, auth: false });
    await startSession(body);
  }

  async function startSession(body) {
    const data = unwrap(body);
    if (!data || !data.accessToken) throw new ApiError(0, 'Unexpected reply from the server.');
    state.token = data.accessToken;
    saveToken(state.token);
    await loadUser();
  }

  function signOut(message) {
    if (state.streamAbort) state.streamAbort.abort();
    state.token = null;
    state.user = null;
    state.documents = null;
    recentQuestions = [];
    state.historyPage = 0;
    state.historyDone = false;
    clearToken();
    $('messages').replaceChildren();
    $('history-list').replaceChildren();
    $('docs-body').replaceChildren();
    setStreaming(false);
    // An expired session goes to the sign-in form; a normal sign out goes to the home page.
    history.replaceState(null, '', message ? '#/signin' : '#/');
    showRoute();
    setAuthError(message || '');
  }

  // ---------------------------------------------------------------- routing

  function routeFromHash() {
    const name = location.hash.replace(/^#\//, '');
    return VIEWS.includes(name) ? name : 'chat';
  }

  function go(route) {
    if (location.hash === `#/${route}`) showRoute();
    else location.hash = `#/${route}`; // the hashchange event calls showRoute()
  }

  function showRoute() {
    const loggedIn = Boolean(state.token && state.user);
    const hash = location.hash.replace(/^#\//, '');
    const authPage = hash === 'signin' || hash === 'signup';

    // A signed-in user has no use for the home or sign-in pages, so move them to the chat.
    if (loggedIn && !VIEWS.includes(hash)) history.replaceState(null, '', '#/chat');
    const route = routeFromHash();

    $('topbar').hidden = !loggedIn;
    $('site-header').hidden = loggedIn;
    $('view-home').hidden = loggedIn || authPage;
    $('view-auth').hidden = loggedIn || !authPage;
    if (!loggedIn) {
      if (authPage) switchTab(hash);
      window.scrollTo(0, 0);
    }
    for (const name of VIEWS) $(`view-${name}`).hidden = !loggedIn || name !== route;

    for (const link of document.querySelectorAll('#nav a')) {
      const active = link.dataset.route === route;
      link.classList.toggle('active', active);
      if (active) link.setAttribute('aria-current', 'page');
      else link.removeAttribute('aria-current');
    }

    if (!loggedIn) return;
    if (route === 'chat') ensureDocuments().then(renderDocSelect);
    else if (route === 'documents') loadDocuments();
    else if (route === 'history') loadHistory(true);
  }

  // ---------------------------------------------------------------- sign in / sign up

  function setAuthError(message) {
    const box = $('auth-error');
    box.textContent = message || '';
    box.hidden = !message;
  }

  function switchTab(which) {
    const signin = which === 'signin';
    $('tab-signin').classList.toggle('active', signin);
    $('tab-signup').classList.toggle('active', !signin);
    $('tab-signin').setAttribute('aria-selected', String(signin));
    $('tab-signup').setAttribute('aria-selected', String(!signin));
    $('form-signin').hidden = !signin;
    $('form-signup').hidden = signin;
    setAuthError('');
  }

  function setBusy(button, busy, idleLabel, busyLabel) {
    button.disabled = busy;
    button.textContent = busy ? busyLabel : idleLabel;
  }

  async function onSignIn(event) {
    event.preventDefault();
    setAuthError('');
    const button = $('signin-btn');
    setBusy(button, true, 'Sign in', 'Signing in…');
    showLoader('Signing you in…');
    try {
      await doLogin($('signin-email').value.trim(), $('signin-password').value);
      $('signin-password').value = '';
      showRoute();
    } catch (error) {
      state.token = null;
      state.user = null;
      clearToken();
      setAuthError(formatError(error));
    } finally {
      setBusy(button, false, 'Sign in', 'Signing in…');
      hideLoader();
    }
  }

  // Draws Google's button. Their script loads on its own, so it may be ready before or after us.
  function setupGoogle() {
    const clientId = window.APP_CONFIG && window.APP_CONFIG.GOOGLE_CLIENT_ID;
    if (!clientId) return;
    const draw = () => {
      window.google.accounts.id.initialize({ client_id: clientId, callback: onGoogleSignIn });
      const dark = window.matchMedia('(prefers-color-scheme: dark)').matches;
      window.google.accounts.id.renderButton($('google-btn'), {
        theme: dark ? 'filled_black' : 'outline',
        shape: 'pill',
        size: 'large',
        text: 'continue_with',
        logo_alignment: 'center',
        width: Math.min(360, window.innerWidth - 100), // fits small phones too
      });
    };
    if (window.google && window.google.accounts) draw();
    else window.onGoogleLibraryLoad = draw;
  }

  async function onGoogleSignIn(reply) {
    setAuthError('');
    showLoader('Signing you in…');
    try {
      const body = await api('/auth/google', {
        method: 'POST', auth: false, json: { credential: reply.credential },
      });
      await startSession(body);
      showRoute();
    } catch (error) {
      state.token = null;
      state.user = null;
      clearToken();
      setAuthError(formatError(error));
    } finally {
      hideLoader();
    }
  }

  async function onSignUp(event) {
    event.preventDefault();
    setAuthError('');
    const button = $('signup-btn');
    setBusy(button, true, 'Create account', 'Creating account…');
    const email = $('signup-email').value.trim();
    const password = $('signup-password').value;
    showLoader('Creating your account…');
    try {
      await api('/auth/register', {
        method: 'POST',
        auth: false,
        json: { email, password, fullName: $('signup-name').value.trim() },
      });
      await doLogin(email, password);
      $('signup-password').value = '';
      toast('Account created. Upload a document to get started.', 'success');
      go('documents');
    } catch (error) {
      state.token = null;
      state.user = null;
      clearToken();
      setAuthError(formatError(error));
    } finally {
      setBusy(button, false, 'Create account', 'Creating account…');
      hideLoader();
    }
  }

  // ---------------------------------------------------------------- documents

  async function loadDocuments() {
    try {
      state.documents = unwrap(await api('/documents')) || [];
    } catch (error) {
      reportError(error);
      if (!state.documents) state.documents = [];
    }
    renderDocuments();
  }

  async function ensureDocuments() {
    if (state.documents === null) await loadDocuments();
  }

  function renderDocuments() {
    const docs = state.documents || [];
    const body = $('docs-body');
    body.replaceChildren();
    $('docs-empty').hidden = docs.length > 0;
    $('docs-table').hidden = docs.length === 0;
    for (const doc of docs) body.append(documentRow(doc));
  }

  function documentRow(doc) {
    const status = String(doc.status || 'UNKNOWN');
    const deleteButton = el('button', {
      className: 'btn btn-ghost btn-danger',
      text: 'Delete',
      attrs: { type: 'button', 'aria-label': `Delete ${doc.title || 'document'}` },
    });
    deleteButton.addEventListener('click', () => deleteDocument(doc, deleteButton));

    return el('tr', {},
      el('td', { className: 'title', text: doc.title || '—' }),
      el('td', { text: doc.fileName || '—' }),
      el('td', { text: String(doc.fileType || '—').toUpperCase() }),
      el('td', { text: formatBytes(doc.fileSize) }),
      el('td', {}, el('span', { className: `badge badge-${status.toLowerCase()}`, text: status })),
      el('td', { text: formatDate(doc.createdAt) }),
      el('td', {}, deleteButton));
  }

  async function deleteDocument(doc, button) {
    if (!window.confirm(`Delete "${doc.title}"? Its stored text chunks are removed too.`)) return;
    button.disabled = true;
    try {
      await api(`/documents/${encodeURIComponent(docId(doc))}`, { method: 'DELETE' });
      toast('Document deleted.', 'success');
      await loadDocuments();
    } catch (error) {
      reportError(error);
      button.disabled = false;
    }
  }

  async function onUpload(event) {
    event.preventDefault();
    const file = $('upload-file').files[0];
    const title = $('upload-title').value.trim();
    const department = $('upload-dept').value.trim();

    if (!file) { toast('Choose a file first.', 'error'); return; }
    const extension = (file.name.split('.').pop() || '').toLowerCase();
    if (!ALLOWED_EXT.includes(extension)) { toast('Only PDF, TXT and Markdown (.md) files are allowed.', 'error'); return; }
    if (file.size === 0) { toast('That file is empty.', 'error'); return; }
    if (file.size > MAX_FILE_BYTES) { toast('That file is larger than 10 MB.', 'error'); return; }
    if (!title) { toast('Title is required.', 'error'); return; }

    // The backend reads title and department as request parameters.
    const query = new URLSearchParams({ title });
    if (department) query.set('department', department);
    const form = new FormData();
    form.append('file', file);

    const button = $('upload-btn');
    setBusy(button, true, 'Upload', 'Processing…');
    try {
      const result = unwrap(await api(`/documents/upload?${query}`, { method: 'POST', body: form, wake: false })) || {};
      toast(`Uploaded. ${result.chunksCreated ?? 0} text chunks stored.`, 'success');
      $('upload-form').reset();
    } catch (error) {
      reportError(error);
    } finally {
      setBusy(button, false, 'Upload', 'Processing…');
    }
    await loadDocuments(); // a failed upload still leaves a FAILED row worth showing
  }

  // ---------------------------------------------------------------- sample document

  async function addSampleDocument(button) {
    const label = button.textContent;
    await ensureDocuments();
    if ((state.documents || []).some((doc) => doc.title === SAMPLE_TITLE && doc.status === 'INGESTED')) {
      toast('The sample is already in your documents.', 'success');
      return;
    }
    const form = new FormData();
    form.append('file', new File([SAMPLE_TEXT], 'sample-return-policy.txt', { type: 'text/plain' }));
    setBusy(button, true, label, 'Adding sample…');
    try {
      const query = new URLSearchParams({ title: SAMPLE_TITLE });
      await api(`/documents/upload?${query}`, { method: 'POST', body: form, wake: false });
      toast('Sample added. Ask: how long do refunds take?', 'success');
    } catch (error) {
      reportError(error);
    } finally {
      setBusy(button, false, label, 'Adding sample…');
    }
    await loadDocuments();
    renderDocSelect();
  }

  // ---------------------------------------------------------------- chat

  let recentQuestions = [];

  function renderDocSelect() {
    const select = $('chat-doc');
    const previous = select.value;
    select.replaceChildren(el('option', { text: 'All my documents', attrs: { value: '' } }));
    const ready = (state.documents || []).filter((doc) => doc.status === 'INGESTED');
    for (const doc of ready) {
      select.append(el('option', { text: doc.title || 'Untitled', attrs: { value: String(docId(doc)) } }));
    }
    if ([...select.options].some((option) => option.value === previous)) select.value = previous;
    $('chat-empty').hidden = ready.length > 0;
  }

  function scrollMessages(force) {
    const box = $('messages');
    const nearBottom = box.scrollHeight - box.scrollTop - box.clientHeight < 80;
    if (force || nearBottom) box.scrollTop = box.scrollHeight;
  }

  function renderSourceChips(container, sources) {
    container.replaceChildren();
    // One chip per document page, holding every passage that was used from it.
    const pages = new Map();
    for (const source of Array.isArray(sources) ? sources : []) {
      const key = `${source.documentId}|${source.page}`;
      if (!pages.has(key)) {
        const label = `${source.documentTitle || 'Document'} · page ${source.page ?? '?'}`;
        pages.set(key, { label, passages: [] });
      }
      if (source.text) pages.get(key).passages.push(source.text);
    }

    const panel = el('div', { className: 'passage' });
    panel.hidden = true;
    let open = null;
    for (const { label, passages } of pages.values()) {
      if (!passages.length) { // saved history keeps titles only
        container.append(el('span', { className: 'chip', text: label }));
        continue;
      }
      const chip = el('button', {
        className: 'chip chip-btn', text: label, attrs: { type: 'button', 'aria-expanded': 'false' },
      });
      chip.addEventListener('click', () => {
        const closing = open === chip;
        if (open) open.setAttribute('aria-expanded', 'false');
        open = closing ? null : chip;
        chip.setAttribute('aria-expanded', String(!closing));
        panel.textContent = passages.join('\n\n…\n\n');
        panel.hidden = closing;
      });
      container.append(chip);
    }
    if (container.querySelector('.chip-btn')) container.append(panel);
    container.hidden = container.childElementCount === 0;
  }

  function addUserMessage(text) {
    $('messages').append(el('div', { className: 'msg msg-user' }, el('div', { className: 'bubble', text })));
    scrollMessages(true);
  }

  function addAssistantMessage() {
    const status = el('div', { className: 'status', text: 'Searching your documents…' });
    const answer = el('div', { className: 'answer' });
    const textNode = document.createTextNode('');
    answer.append(textNode);
    const sources = el('div', { className: 'chips' });
    sources.hidden = true;
    const bubble = el('div', { className: 'bubble' }, status, answer, sources);
    $('messages').append(el('div', { className: 'msg msg-assistant' }, bubble));
    scrollMessages(true);

    return {
      appendText(text) {
        status.remove();
        textNode.data += text;
        scrollMessages(false);
      },
      setSources(list) {
        status.remove();
        renderSourceChips(sources, list);
        scrollMessages(false);
      },
      note(message) {
        status.remove();
        bubble.append(el('div', { className: 'note', text: message }));
      },
      fail(message) {
        status.remove();
        bubble.append(el('div', { className: 'alert alert-error', text: message }));
        scrollMessages(false);
      },
    };
  }

  function setStreaming(on) {
    $('chat-send').disabled = on;
    $('chat-input').disabled = on;
    $('chat-stop').hidden = !on;
  }

  function updateCount() {
    $('chat-count').textContent = `${$('chat-input').value.length} / ${MAX_QUESTION}`;
  }

  // One server-sent event is a block of lines ended by a blank line:
  //   event:token
  //   data:Hello
  // The text after "data:" is kept exactly as sent, because a token such as " world" starts with a space.
  function parseEvent(block) {
    let event = 'message';
    const data = [];
    for (const line of block.split('\n')) {
      if (line.startsWith('event:')) event = line.slice(6).trim();
      else if (line.startsWith('data:')) data.push(line.slice(5));
    }
    return { event, data: data.join('\n') };
  }

  function safeJson(text) {
    try { return JSON.parse(text); } catch (e) { return []; }
  }

  async function streamAnswer(question, documentId, view, signal) {
    const payload = { question };
    if (documentId) payload.documentId = documentId;
    if (recentQuestions.length) payload.previousQuestion = recentQuestions.join(' ').slice(-1000);

    let response;
    try {
      response = await withProgress(() => fetch(`${API}/chat/stream`, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Accept: 'text/event-stream, application/json',
          Authorization: `Bearer ${state.token}`,
        },
        body: JSON.stringify(payload),
        signal,
      }));
    } catch (error) {
      if (error && error.name === 'AbortError') throw error;
      throw new ApiError(0, NETWORK_MESSAGE);
    }

    if (!response.ok) throw await toApiError(response, true);
    if (!response.body) throw new ApiError(0, 'This browser cannot show streaming answers.');

    const reader = response.body.getReader();
    const decoder = new TextDecoder('utf-8');
    let buffer = '';
    let finished = false;

    const handle = ({ event, data }) => {
      if (event === 'token') {
        view.appendText(data);
      } else if (event === 'sources') {
        view.setSources(safeJson(data));
      } else if (event === 'error') {
        finished = true;
        view.fail(data || 'Could not generate an answer. Please try again.');
      } else if (event === 'done') {
        finished = true;
      }
    };

    try {
      for (;;) {
        const { done, value } = await reader.read();
        if (done) break;
        buffer += decoder.decode(value, { stream: true });
        buffer = buffer.replace(/\r\n/g, '\n');
        let boundary;
        while ((boundary = buffer.indexOf('\n\n')) !== -1) {
          const block = buffer.slice(0, boundary);
          buffer = buffer.slice(boundary + 2);
          handle(parseEvent(block));
        }
      }
    } catch (error) {
      if (error && error.name === 'AbortError') throw error;
      throw new ApiError(0, 'The connection was lost while the answer was streaming.');
    }

    buffer += decoder.decode();
    if (buffer.trim()) handle(parseEvent(buffer.replace(/\r\n/g, '\n')));
    if (!finished) view.note('The connection ended before the answer was complete.');
  }

  async function onSend(event) {
    event.preventDefault();
    if (state.streamAbort) return;

    const input = $('chat-input');
    const question = input.value.trim();
    if (!question) return;
    if (question.length > MAX_QUESTION) { toast(`Questions can be at most ${MAX_QUESTION} characters.`, 'error'); return; }

    const documentId = $('chat-doc').value || null;
    input.value = '';
    updateCount();
    addUserMessage(question);
    const view = addAssistantMessage();

    const controller = new AbortController();
    state.streamAbort = controller;
    setStreaming(true);
    try {
      await streamAnswer(question, documentId, view, controller.signal);
      // Remember the last two questions so follow-ups are understood
      recentQuestions = [...recentQuestions, question].slice(-2);
    } catch (error) {
      if (error.name === 'AbortError') view.note('Stopped.');
      else if (!error.handled) view.fail(formatError(error));
    } finally {
      state.streamAbort = null;
      setStreaming(false);
      if (state.token) input.focus();
    }
  }

  function newChat() {
    recentQuestions = [];
    if (state.streamAbort) state.streamAbort.abort();
    $('messages').replaceChildren();
    $('chat-input').focus();
  }

  // ---------------------------------------------------------------- history

  function historyItem(item) {
    const answer = el('div', { className: 'answer', text: item.answer || '(no answer saved)' });
    const chips = el('div', { className: 'chips' });
    renderSourceChips(chips, item.sources);

    const askAgain = el('button', { className: 'btn', text: 'Ask again', attrs: { type: 'button' } });
    askAgain.addEventListener('click', () => {
      $('chat-input').value = item.question || '';
      updateCount();
      go('chat');
      setTimeout(() => $('chat-input').focus(), 0);
    });

    const summary = el('summary', { text: item.question || '(empty question)' },
      el('span', { className: 'when', text: formatDate(item.createdAt) }));

    return el('details', { className: 'hist' }, summary, answer, chips, askAgain);
  }

  async function loadHistory(reset) {
    if (reset) {
      state.historyPage = 0;
      state.historyDone = false;
      $('history-list').replaceChildren();
    }
    if (state.historyDone) return;
    try {
      const items = unwrap(await api(`/chat/history?page=${state.historyPage}&size=${HISTORY_PAGE_SIZE}`)) || [];
      for (const item of items) $('history-list').append(historyItem(item));
      state.historyPage += 1;
      if (items.length < HISTORY_PAGE_SIZE) state.historyDone = true;
    } catch (error) {
      reportError(error);
    }
    $('history-more').hidden = state.historyDone;
    $('history-empty').hidden = $('history-list').childElementCount > 0;
  }

  // ---------------------------------------------------------------- start

  function wireEvents() {
    $('tab-signin').addEventListener('click', () => go('signin'));
    $('tab-signup').addEventListener('click', () => go('signup'));
    $('form-signin').addEventListener('submit', onSignIn);
    $('form-signup').addEventListener('submit', onSignUp);
    $('signout').addEventListener('click', () => signOut(''));

    for (const box of document.querySelectorAll('.show-password')) {
      box.addEventListener('change', () => {
        $(box.dataset.target).type = box.checked ? 'text' : 'password';
      });
    }

    $('upload-form').addEventListener('submit', onUpload);
    $('docs-refresh').addEventListener('click', loadDocuments);

    $('chat-form').addEventListener('submit', onSend);
    $('chat-input').addEventListener('input', updateCount);
    $('chat-input').addEventListener('keydown', (event) => {
      // Enter sends, Shift+Enter adds a new line
      if (event.key === 'Enter' && !event.shiftKey && !event.isComposing) {
        event.preventDefault();
        $('chat-form').dispatchEvent(new Event('submit', { cancelable: true, bubbles: true }));
      }
    });
        // Clicking an example question on the welcome screen asks it straight away.
        for (const button of document.querySelectorAll('.suggestion')) {
          button.addEventListener('click', () => {
            $('chat-input').value = button.textContent.trim();
            updateCount();
            $('chat-form').requestSubmit();
          });
        }

        // Fill the title from the file name ("refund-policy.pdf" -> "refund policy") if the title is empty.
        $('upload-file').addEventListener('change', () => {
          const file = $('upload-file').files[0];
          if (file && !$('upload-title').value.trim()) {
            $('upload-title').value = file.name.replace(/\.[^.]+$/, '').replace(/[-_]+/g, ' ').trim();
          }
        });
    $('chat-stop').addEventListener('click', () => { if (state.streamAbort) state.streamAbort.abort(); });
    $('chat-new').addEventListener('click', newChat);

    $('history-more').addEventListener('click', () => loadHistory(false));
    window.addEventListener('hashchange', showRoute);

    for (const button of document.querySelectorAll('.sample-btn')) {
      button.addEventListener('click', () => addSampleDocument(button));
    }
    $('chat-doc').addEventListener('change', () => { recentQuestions = []; });

    // Menu links that jump to a part of the home page. The address bar uses # for routing,
    // so these scroll by script.
    for (const link of document.querySelectorAll('[data-scroll]')) {
      link.addEventListener('click', (event) => {
        event.preventDefault();
        if (location.hash !== '#/') history.pushState(null, '', '#/');
        showRoute();
        $(link.dataset.scroll).scrollIntoView({ behavior: 'smooth' });
      });
    }
  }

  // Free hosting puts the backend to sleep after a while. A cheap request on page load starts it
  // waking up while the user is still looking at the sign-in screen.
  function wakeServer() {
    if (!window.APP_CONFIG || !window.APP_CONFIG.API_BASE) return;
    fetch(window.APP_CONFIG.API_BASE + '/actuator/health', { cache: 'no-store' }).catch(() => {});
  }

  async function init() {
    wireEvents();
    setupGoogle();
    updateCount();
    wakeServer();
    state.token = loadToken();
    if (state.token) {
      showLoader('Loading your workspace…');
      try {
        await loadUser();
      } catch (error) {
        // Only throw the token away when the server says it is no longer valid (401 clears it
        // already). If the server was just asleep or unreachable, keep it for the next visit.
        state.user = null;
        if (error && (error.status === 401 || error.status === 403)) {
          state.token = null;
          clearToken();
        }
      }
    }
    showRoute();
    hideLoader();
  }

  init();
})();