// Where the API lives. On localhost the page and the API share one address, so no prefix is needed.
window.APP_CONFIG = {
  GOOGLE_CLIENT_ID: '664470856769-25thjvp28epifisas8fdni8bnalc7nj0.apps.googleusercontent.com',
  API_BASE: ['localhost', '127.0.0.1'].includes(location.hostname)
    ? ''
    : 'https://recallix-w8hc.onrender.com'
};
