import ws from 'k6/ws';
import { check } from 'k6';
import { Trend } from 'k6/metrics';

const deliveryLatency = new Trend('discussion_delivery_latency', true);
const websocketUrl = __ENV.WS_URL || 'ws://localhost:8080/ws/discussions/load-test';

export const options = {
  scenarios: {
    concurrent_discussions: {
      executor: 'constant-vus',
      vus: 100,
      duration: '1m',
    },
  },
  thresholds: {
    ws_connecting: ['p(95)<1000'],
    discussion_delivery_latency: ['p(95)<1000'],
  },
};

export default function () {
  const response = ws.connect(websocketUrl, {}, (socket) => {
    socket.on('open', () => {
      check(true, { 'discussion connection established': (value) => value });
      socket.setInterval(() => {
        socket.send(JSON.stringify({
          sender: __VU,
          sentAt: Date.now(),
          text: 'load-test',
        }));
      }, 1000);
    });

    socket.on('message', (message) => {
      const receivedAt = Date.now();
      try {
        const payload = JSON.parse(message);
        if (Number.isFinite(payload.sentAt)) {
          deliveryLatency.add(receivedAt - payload.sentAt);
        }
      } catch {
        check(false, { 'discussion message is valid JSON': (value) => value });
      }
    });

    socket.setTimeout(() => socket.close(), 55000);
  });

  check(response, { 'discussion handshake returns 101': (r) => r && r.status === 101 });
}
