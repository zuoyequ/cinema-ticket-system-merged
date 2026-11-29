// Kubernetes NodePort stays stable when backend Pods restart.
// To use Docker Compose instead, change this one value to http://127.0.0.1:8080.
module.exports = { API_BASE_URL: 'http://127.0.0.1:30080' };
