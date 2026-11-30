import * as echarts from '../../ec-canvas/echarts';

const { API_BASE_URL, CINEMA_GATEWAY_URL } = require('../../utils/api.js');
const programmePath = '/pages/hybrid/hybrid';

function requestList(path, data, fallback) {
  return new Promise((resolve, reject) => {
    wx.request({
      url: `${API_BASE_URL}${path}`,
      data,
      timeout: 5000,
      success: ({ statusCode, data: response }) => {
        if (statusCode === 404 && fallback) {
          resolve(requestList(fallback, data));
        } else if (statusCode === 200 && Array.isArray(response)) {
          resolve(response);
        } else {
          reject(new Error(`影院接口返回 ${statusCode}`));
        }
      },
      fail: reject
    });
  });
}

Page({
  data: {
    status: 'loading',
    chartConfig: { lazyLoad: true },
    metric: 'score',
    chartStatus: '',
    chartHeight: 250,
    films: [],
    selectedFilm: null,
    screenings: [],
    screeningStatus: '',
    webUrl: '',
    webFailed: false
  },

  onLoad(options) {
    this.alive = true;
    this.screeningCache = new Map();
    if (options.view === 'web') {
      this.webMovieId = /^\d+$/.test(options.movieId || '') ? options.movieId : '';
      this.openWeb();
    } else {
      this.loadCatalogue();
    }
  },

  // 同学A：把原生页选中的影片 ID 传给 WebView，H5 自动打开对应详情。
  openWeb() {
    const query = this.webMovieId ? `?movieId=${encodeURIComponent(this.webMovieId)}` : '';
    this.setData({ webFailed: false, webUrl: `${CINEMA_GATEWAY_URL}/h5/${query}` });
  },

  goToWeb() {
    const film = this.data.selectedFilm;
    const query = film ? `&movieId=${encodeURIComponent(film.id)}` : '';
    wx.navigateTo({ url: `${programmePath}?view=web${query}` });
  },

  onWebError() {
    this.setData({ webUrl: '', webFailed: true });
  },

  // 同学A：从影片接口提取合法评分，排片从相同网关的场次接口获取。
  async loadCatalogue() {
    this.setData({ status: 'loading' });
    try {
      const data = await requestList('/api/cinema/films', undefined, '/get_moviecontent3');
      if (!this.alive) return;
      const films = data.filter(film => film && /^\d+$/.test(film.id) && film.movie_name).map(film => {
        const score = Number(film.score);
        const hasScore = String(film.score ?? '').trim() && Number.isFinite(score) && score >= 0 && score <= 10;
        return { id: String(film.id), name: film.movie_name, score: hasScore ? score : null };
      }).sort((first, second) => (second.score ?? -1) - (first.score ?? -1));

      this.setData({
        status: films.length ? 'ready' : 'empty',
        films,
        chartHeight: Math.max(242, Math.min(500, 60 + films.length * 42))
      }, () => {
        if (!this.alive || !films.length) return;
        this.initChart();
        this.chooseFilm(films[0].id);
      });
    } catch {
      if (this.alive) this.setData({ status: 'error' });
    }
  },

  getScreenings(id) {
    if (!this.screeningCache.has(id)) {
      const request = requestList('/api/cinema/screenings', { index: id }, '/get_buyticket')
        .catch(error => {
          this.screeningCache.delete(id);
          throw error;
        });
      this.screeningCache.set(id, request);
    }
    return this.screeningCache.get(id);
  },

  async chooseFilm(id) {
    const film = this.data.films.find(item => item.id === id);
    if (!film) return;
    this.setData({ selectedFilm: film, screenings: [], screeningStatus: 'loading' });
    this.drawChart();
    try {
      const screenings = await this.getScreenings(id);
      if (this.alive && this.data.selectedFilm.id === id) {
        this.setData({ screenings, screeningStatus: screenings.length ? 'ready' : 'empty' });
      }
    } catch {
      if (this.alive && this.data.selectedFilm.id === id) this.setData({ screeningStatus: 'error' });
    }
  },

  pickFilm(event) {
    this.chooseFilm(String(event.currentTarget.dataset.id));
  },

  reloadScreenings() {
    this.chooseFilm(this.data.selectedFilm.id);
  },

  // 同学A：切换业务指标时更新同一个 ECharts 实例，并复用已加载的排片。
  async changeMetric(event) {
    const metric = event.currentTarget.dataset.metric;
    if (metric === this.data.metric) return;
    this.setData({ metric, chartStatus: '' });
    if (metric === 'score') {
      this.drawChart();
      return;
    }
    this.screeningCounts = null;
    this.setData({ chartStatus: '正在读取各影片排片…' });
    this.drawChart();
    const values = await Promise.all(this.data.films.map(async film => {
      try { return [film.id, (await this.getScreenings(film.id)).length]; }
      catch { return [film.id, null]; }
    }));
    if (!this.alive || this.data.metric !== metric) return;
    this.screeningCounts = new Map(values);
    this.setData({ chartStatus: values.some(([, count]) => count === null) ? '部分影片排片暂不可用。' : '' });
    this.drawChart();
  },

  initChart() {
    const component = this.selectComponent('#movie-scores');
    if (!component) return;
    component.init((canvas, width, height, devicePixelRatio) => {
      if (!this.alive) return null;
      const chart = echarts.init(canvas, null, { width, height, devicePixelRatio });
      canvas.setChart(chart);
      chart.on('click', event => {
        if (event.data?.filmId) this.chooseFilm(event.data.filmId);
      });
      this.chart = chart;
      this.drawChart();
      return chart;
    });
  },

  drawChart() {
    if (!this.chart) return;
    const isScore = this.data.metric === 'score';
    const metricName = isScore ? '影片评分' : '排片场次';
    const entries = this.data.films.map(film => ({
      name: film.name,
      filmId: film.id,
      value: isScore ? film.score : this.screeningCounts?.get(film.id)
    })).filter(film => film.value != null).sort((first, second) => second.value - first.value);

    this.chart.setOption({
      grid: { left: 12, right: 25, top: 18, bottom: 15, containLabel: true },
      tooltip: { trigger: 'axis' },
      xAxis: isScore
        ? { type: 'value', min: 0, max: 10, name: '分', nameGap: 4 }
        : { type: 'value', min: 0, minInterval: 1, name: '场', nameGap: 4 },
      yAxis: {
        type: 'category', inverse: true, data: entries.map(film => film.name),
        axisLabel: { formatter: name => name.length > 7 ? `${name.slice(0, 7)}…` : name }
      },
      series: [{
        name: metricName, type: 'bar', barMaxWidth: 30,
        data: entries.map(film => ({
          value: film.value, filmId: film.filmId,
          itemStyle: { color: this.data.selectedFilm?.id === film.filmId ? '#147781' : '#80bdc1' }
        })),
        label: { show: true, position: 'right', color: '#173940' }
      }]
    }, true);
  },

  onUnload() {
    this.alive = false;
    if (this.chart) this.chart.dispose();
  }
});
