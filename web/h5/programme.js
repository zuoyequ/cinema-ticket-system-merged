// 同学A：利用同一个 Nginx 入口读取影片和排片，并接收小程序传来的影片 ID。
const statusMessage = document.querySelector('#status');
const movieList = document.querySelector('#movies');
const search = document.querySelector('#search');
const sort = document.querySelector('#sort');
const retryButton = document.querySelector('#retry');
const filmDetail = document.querySelector('#film-detail');
const screeningList = document.querySelector('#screenings');
const screeningStatus = document.querySelector('#screening-status');
const screeningRetry = document.querySelector('#screenings-retry');
const incomingFilmId = new URLSearchParams(location.search).get('movieId');
const screeningCache = new Map();
let catalogue = [];
let selectedFilm = null;

async function fetchList(url) {
  const response = await fetch(url);
  if (!response.ok) throw new Error(`影院接口返回 ${response.status}`);
  const data = await response.json();
  if (!Array.isArray(data)) throw new Error('影院接口返回格式有误');
  return data;
}

function renderMovies() {
  const keyword = search.value.trim().toLowerCase();
  const results = catalogue.filter(movie => {
    return `${movie.movie_name} ${movie.style || ''}`.toLowerCase().includes(keyword);
  });
  if (sort.value === 'name') {
    results.sort((a, b) => a.movie_name.localeCompare(b.movie_name, 'zh-CN'));
  } else {
    const direction = sort.value === 'score-asc' ? 1 : -1;
    results.sort((a, b) => {
      if (a.rating == null || b.rating == null) return Number(a.rating == null) - Number(b.rating == null);
      return direction * (a.rating - b.rating);
    });
  }

  movieList.replaceChildren();
  for (const movie of results) {
    const item = document.createElement('li');
    const card = document.createElement('button');
    card.type = 'button';
    card.className = 'film-card';
    card.setAttribute('aria-pressed', String(movie.id === selectedFilm?.id));
    card.addEventListener('click', () => openFilm(movie));

    const poster = /^\/icon\/([^/\\]+\.(?:png|jpe?g|webp))$/i.exec(movie.url || '');
    if (poster) {
      const image = document.createElement('img');
      image.className = 'poster';
      image.alt = '';
      image.src = `/h5/posters/${encodeURIComponent(poster[1])}`;
      image.addEventListener('error', () => image.remove(), { once: true });
      card.append(image);
    }

    const text = document.createElement('span');
    const title = document.createElement('strong');
    const genre = document.createElement('span');
    const score = document.createElement('span');
    title.textContent = movie.movie_name;
    genre.className = 'genre';
    genre.textContent = movie.style?.trim() || '';
    text.append(title, genre);
    score.className = 'score';
    score.textContent = movie.rating == null ? '暂无评分' : `${movie.rating} 分`;
    card.append(text, score);
    item.append(card);
    movieList.append(item);
  }

  statusMessage.textContent = results.length ? `共 ${results.length} 部影片，点击查看排片。` : '没有匹配的影片。';
  filmDetail.hidden = !results.includes(selectedFilm);
}

async function openFilm(movie) {
  selectedFilm = movie;
  renderMovies();
  document.querySelector('#detail-title').textContent = movie.movie_name;
  document.querySelector('#detail-summary').textContent = movie.content || '暂无影片简介。';
  screeningList.replaceChildren();
  screeningRetry.hidden = true;
  screeningStatus.textContent = '正在查询排片…';

  try {
    if (!screeningCache.has(movie.id)) {
      const screenings = fetchList(`/api/cinema/screenings?index=${encodeURIComponent(movie.id)}`)
        .catch(error => {
          screeningCache.delete(movie.id);
          throw error;
        });
      screeningCache.set(movie.id, screenings);
    }
    const screenings = await screeningCache.get(movie.id);
    if (selectedFilm !== movie) return;

    for (const screening of screenings) {
      const item = document.createElement('li');
      item.className = 'screening';
      item.textContent = `${screening.time} ${screening.time_start} · ${screening.seat} · ${screening.price}`;
      screeningList.append(item);
    }
    screeningStatus.textContent = screenings.length ? `共 ${screenings.length} 场` : '暂无排片。';
  } catch {
    if (selectedFilm !== movie) return;
    screeningStatus.textContent = '排片暂时无法加载。';
    screeningRetry.hidden = false;
  }
}

async function loadMovies() {
  statusMessage.textContent = '正在加载影片…';
  retryButton.hidden = true;
  try {
    catalogue = (await fetchList('/api/cinema/films'))
      .filter(movie => movie && /^\d+$/.test(movie.id) && movie.movie_name)
      .map(movie => {
        const score = Number(movie.score);
        const hasScore = String(movie.score ?? '').trim() && Number.isFinite(score) && score >= 0 && score <= 10;
        return { ...movie, rating: hasScore ? score : null };
      });
    const initial = catalogue.find(movie => String(movie.id) === incomingFilmId);
    if (initial) openFilm(initial);
    else renderMovies();
    search.disabled = false;
    sort.disabled = false;
  } catch {
    statusMessage.textContent = '影片暂时无法加载，请重试。';
    retryButton.hidden = false;
  }
}

search.disabled = true;
sort.disabled = true;
search.addEventListener('input', renderMovies);
sort.addEventListener('change', renderMovies);
retryButton.addEventListener('click', loadMovies);
screeningRetry.addEventListener('click', () => openFilm(selectedFilm));
loadMovies();
