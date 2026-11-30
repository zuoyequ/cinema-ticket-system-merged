// 同学A：影院场刊的 WebView 通过 Nginx 访问。用 Compose 演示时，API_BASE_URL 也设为 CINEMA_GATEWAY_URL。
const CINEMA_GATEWAY_URL = 'http://127.0.0.1:8080';
const API_BASE_URL = 'http://127.0.0.1:30080';

module.exports = { API_BASE_URL, CINEMA_GATEWAY_URL };
