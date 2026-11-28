(() => {
  const carousel = document.querySelector('[data-carousel]');
  if (!carousel) return;
  const en = document.documentElement.lang === 'en';
  // 文件顺序固定，文案按语言各取一列
  const files = ['tv-sources', 'tv-channels', 'tv-play', 'tv-info', 'phone-play', 'phone-channels'];
  const [pause, play, pauseLabel, playLabel, rows] = en ? [
    'Pause', 'Play', 'Pause automatic playback', 'Start automatic playback',
    [
      ['TV · Sources', 'Browse sources and channels together on the big screen.', 'Televe sources and channels on TV'],
      ['TV · Channels', 'Browse channels and sources on the big screen.', 'Televe channel list on TV'],
      ['TV · Playback', 'Settle in and let the picture take centre stage.', 'Televe playback on TV'],
      ['TV · Channel info', 'See live channel details at a glance.', 'Televe channel information panel on TV'],
      ['Phone · Playback', 'Live TV, wherever your Android device goes.', 'Televe playback on a phone'],
      ['Phone · Channels', 'Find your next channel with a touch.', 'Televe channel list on a phone']
    ]
  ] : [
    '暂停', '播放', '暂停自动播放', '开始自动播放',
    [
      ['电视 · 来源', '来源与频道同屏，浏览切换一目了然。', 'Televe 电视来源与频道同屏界面'],
      ['电视 · 频道', '在大屏上浏览频道与来源。', 'Televe 电视频道列表'],
      ['电视 · 播放', '沉浸观看，让画面成为主角。', 'Televe 电视播放界面'],
      ['电视 · 频道信息', '实时频道详情，一目了然。', 'Televe 电视频道信息面板'],
      ['手机 · 播放', '随身屏幕，也能轻松看直播。', 'Televe 手机播放界面'],
      ['手机 · 频道', '轻点屏幕，找到想看的频道。', 'Televe 手机频道列表']
    ]
  ];
  const el = name => carousel.querySelector(`[data-${name}]`);
  const image = el('image');
  const dots = [...carousel.querySelectorAll('.dots button')];
  const toggle = el('autoplay');
  const live = carousel.querySelector('[aria-live]');
  const title = el('title');
  const description = el('description');
  const count = el('count');
  const reduced = matchMedia('(prefers-reduced-motion: reduce)');
  let index = 0;
  let playing = !reduced.matches;
  let timer;

  // 空闲时预取下一张，既不拖慢首屏，切换也不出现空白帧
  function preload(next) {
    const load = () => { new Image().src = `${carousel.dataset.base}${files[(next + files.length) % files.length]}.webp`; };
    if (window.requestIdleCallback) requestIdleCallback(load, { timeout: 3000 });
    else setTimeout(load, 1200);
  }

  function show(next, auto) {
    live.setAttribute('aria-live', auto ? 'off' : 'polite');
    const total = rows.length;
    index = (next + total) % total;
    const [heading, text, alt] = rows[index];
    image.src = `${carousel.dataset.base}${files[index]}.webp`;
    image.alt = alt;
    preload(index + 1);
    title.textContent = heading;
    description.textContent = text;
    count.textContent = `${String(index + 1).padStart(2, '0')} / ${String(total).padStart(2, '0')}`;
    dots.forEach((dot, i) => i === index ? dot.setAttribute('aria-current', 'true') : dot.removeAttribute('aria-current'));
  }

  function schedule() {
    clearInterval(timer);
    const running = playing && !document.hidden;
    if (running) timer = setInterval(() => show(index + 1, true), 5000);
    toggle.textContent = playing ? pause : play;
    toggle.setAttribute('aria-label', playing ? pauseLabel : playLabel);
  }

  function navigate(next) {
    show(next);
    schedule();
  }

  el('prev').addEventListener('click', () => navigate(index - 1));
  el('next').addEventListener('click', () => navigate(index + 1));
  dots.forEach((dot, i) => dot.addEventListener('click', () => navigate(i)));
  toggle.addEventListener('click', () => {
    playing = !playing;
    schedule();
  });
  document.addEventListener('visibilitychange', schedule);
  reduced.addEventListener('change', event => {
    if (!event.matches) return;
    playing = false;
    schedule();
  });

  let start = null;
  const frame = carousel.querySelector('.slide-frame');
  frame.addEventListener('touchstart', event => {
    start = event.touches.length === 1 ? [event.touches[0].clientX, event.touches[0].clientY] : null;
  }, { passive: true });
  frame.addEventListener('touchend', event => {
    const touch = event.changedTouches[0];
    if (!start || event.touches.length || event.changedTouches.length !== 1) {
      start = null;
      return;
    }
    const dx = touch.clientX - start[0];
    const dy = touch.clientY - start[1];
    start = null;
    if (Math.abs(dx) > 50 && Math.abs(dx) > Math.abs(dy) * 1.3) navigate(index + (dx < 0 ? 1 : -1));
  }, { passive: true });
  frame.addEventListener('touchcancel', () => { start = null; }, { passive: true });

  show(0, false);
  schedule();
})();
