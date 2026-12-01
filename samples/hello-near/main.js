// Hello Near — минимальный .bip-плагин NearTok.
//
// ABI строковый: хук получает JSON-строку и возвращает JSON-строку
// (или null, чтобы ничего не менять).

near.registerHook('feed_item', function (payloadJson) {
  var item = JSON.parse(payloadJson);
  var tag = ' #NearTok';

  if (!item.description) {
    item.description = 'NearTok' + tag;
  } else if (item.description.indexOf('#NearTok') < 0) {
    item.description = item.description + tag;
  }

  if (item.hashtags && item.hashtags.indexOf('NearTok') < 0) {
    item.hashtags.push('NearTok');
  }

  near.log('feed_item: ' + (item.id || 'без id'));
  return JSON.stringify(item);
});

// Пункт меню видео. Без action плагин возвращает дополнительные пункты,
// с action — выполняет выбранное действие и может вернуть message.
near.registerHook('video_menu', function (payloadJson) {
  var payload = JSON.parse(payloadJson);

  if (payload.action) {
    near.log('video_menu: ' + payload.action);
    return JSON.stringify({
      message: 'Hello Near: ' + payload.action
    });
  }

  return JSON.stringify({
    items: [
      {
        id: 'hello.near.greet',
        title: 'Поздороваться с автором',
        icon: 'waving_hand',
        hook: 'video_menu'
      }
    ]
  });
});

near.registerHook('settings_entry', function (payloadJson) {
  var payload = JSON.parse(payloadJson);
  near.log('settings_entry: ' + payload.action);
  return JSON.stringify({
    message: 'Плагин работает, настройка применена'
  });
});

near.registerHook('color_scheme', function (payloadJson) {
  var palette = JSON.parse(payloadJson);
  palette.primary = 0xFF00C853 | 0;
  palette.secondary = 0xFF7B04DC | 0;
  palette.tertiary = 0xFF00BFA5 | 0;
  return JSON.stringify(palette);
});

near.registerHook('startup', function () {
  near.log('Hello Near загружен, версия ' + near.storage.get('runs', '0'));
  var runs = parseInt(near.storage.get('runs', '0'), 10) + 1;
  near.storage.set('runs', String(runs));
  return null;
});
