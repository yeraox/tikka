// The load test of Tikka (docs/fases/fase-9.md): 1,000 buyers rush the event "Carga A" at the same moment.
//   500 numbered seats (buyers take 1 or 2 at random) and a floor of 200 places (buyers take 1 to 4).
//   There is one purchase per account: one buyer in five wants the floor, the rest want seats and settle for the floor.
// MODE=smoke runs 50 buyers to check the scripts; MODE=warmup runs 300 (to warm the JVMs up before the
// real thing, like a deployed instance would be); MODE=full (default) runs 1,000.
import http from 'k6/http';
import { check, sleep } from 'k6';
import { Counter } from 'k6/metrics';

const BASE = __ENV.BASE_URL || 'http://nginx';
const MODE = __ENV.MODE || 'full';
const BUYERS = { smoke: 50, warmup: 300, full: 1000 }[MODE];
const GUN_DELAY_MS = { smoke: 15000, warmup: 25000, full: 60000 }[MODE]; // time to log everybody in before the rush
// crowd (default): each buyer reacts 0-5 s after the opening and thinks 0.3-1 s between attempts.
// stampede: everybody at the same millisecond, retrying at once (the harshest case, bots included).
const PROFILE = __ENV.PROFILE || 'crowd';
const CROWD = PROFILE !== 'stampede';
const PASSWORD = 'load-password';
const DECLINING_CARD = '4000000000000002'; // the simulated gateway rejects it
const DECLINING_BUYERS = 4; // ids 1..4 start with it (a card may hold 4 places per event)
const MAX_ATTEMPTS = 5; // attempts to reserve seats per buyer; the rate limit is 10 a minute

const unexpected = new Counter('unexpected_status'); // an answer no buyer should ever get
const unresolved = new Counter('orders_unresolved'); // an order still pending when the buyer gave up
const seatsPaid = new Counter('places_paid');
const seatConflicts = new Counter('seat_conflicts'); // 409: somebody was faster (normal)
const payRaced = new Counter('pay_raced'); // pay refused (PAYMENT_IN_PROGRESS) because the reservation was not back yet after a decline
const retriesPaid = new Counter('retries_paid'); // paid after the first card was rejected

export const options = {
  scenarios: {
    buyers: { executor: 'per-vu-iterations', vus: BUYERS, iterations: 1, maxDuration: '15m' },
  },
  thresholds: {
    // the stampede (everybody at the same millisecond, no think time) is the stress case: a looser limit
    'http_req_duration{name:reserve}': [CROWD ? 'p(95)<500' : 'p(95)<2000'],
    unexpected_status: ['count==0'],
    orders_unresolved: ['count==0'],
    checks: ['rate==1'],
    // no limit: they only make k6 report these requests separately
    'http_req_duration{name:login}': ['p(95)<1e9'],
    'http_req_duration{name:pay}': ['p(95)<1e9'],
    'http_req_duration{name:order}': ['p(95)<1e9'],
  },
};

const JSON_HEADERS = { 'Content-Type': 'application/json' };

function expect(res, statuses, what) {
  if (!statuses.includes(res.status)) {
    unexpected.add(1);
    console.error(`${what}: unexpected ${res.status} ${String(res.body).substring(0, 200)}`);
    return false;
  }
  return true;
}

function xsrf() {
  const cookies = http.cookieJar().cookiesForURL(BASE + '/')['XSRF-TOKEN'];
  return cookies && cookies.length ? cookies[0] : '';
}

function headers() {
  return { 'Content-Type': 'application/json', 'X-XSRF-TOKEN': xsrf() };
}

function post(path, body, name) {
  return http.post(BASE + path, body === null ? null : JSON.stringify(body), { headers: headers(), tags: { name } });
}

export function setup() {
  const event = http.get(`${BASE}/api/events`).json().find((e) => e.name === 'Carga A');
  if (!event) {
    throw new Error('The event "Carga A" is missing: run load-test/seed.sql');
  }
  const zones = http.get(`${BASE}/api/events/${event.id}`).json().zones;
  const stalls = zones.find((z) => z.type === 'SEATED').id;
  const floor = zones.find((z) => z.type === 'GENERAL').id;
  const seats = http.get(`${BASE}/api/events/${event.id}/zones/${stalls}/seats`).json().map((s) => s.id);
  return { event: event.id, stalls, floor, seats, gun: Date.now() + GUN_DELAY_MS };
}

function card(id) {
  return '4242' + '00000000' + String(id).padStart(4, '0'); // 16 digits, one card per buyer
}

function pick(list, count) {
  const chosen = new Set();
  while (chosen.size < Math.min(count, list.length)) {
    chosen.add(list[Math.floor(Math.random() * list.length)]);
  }
  return [...chosen];
}

/** Pays the reservation and waits for the answer. Returns the final status of the order, or null. */
function pay(reservationId, cardNumber) {
  let res = post(`/api/reservations/${reservationId}/orders`, { cardNumber }, 'pay');
  // known race (docs/fases/fase-9.md): after a decline the order shows FAILED a moment before the reservation is back
  for (let i = 0; i < 10 && res.status === 409 && res.body.includes('PAYMENT_IN_PROGRESS'); i++) {
    payRaced.add(1);
    sleep(0.2);
    res = post(`/api/reservations/${reservationId}/orders`, { cardNumber }, 'pay');
  }
  if (!expect(res, [202], 'pay')) {
    return null;
  }
  const orderId = res.json().id;
  for (let i = 0; i < 80; i++) {
    const order = http.get(`${BASE}/api/orders/${orderId}`, { tags: { name: 'order' } });
    if (!expect(order, [200], 'order')) {
      return null;
    }
    const status = order.json().status;
    if (status !== 'PENDING') {
      return status;
    }
    sleep(0.5);
  }
  unresolved.add(1);
  return null;
}

/** Opens the purchase session of the event: reserving needs one (phase 11). */
function checkout(eventId) {
  return expect(post(`/api/events/${eventId}/checkout`, null, 'checkout'), [200], 'checkout');
}

/** Buys random seats, other ones when somebody was faster. Returns false if the buyer ends without any. */
function buySeats(data, id) {
  let candidates = data.seats.slice();
  const declining = id <= DECLINING_BUYERS;
  const quantity = declining ? 1 : 1 + Math.floor(Math.random() * 2);
  for (let attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
    const seatIds = pick(candidates, quantity);
    const res = post(`/api/events/${data.event}/reservations`, { zoneId: data.stalls, seatIds }, 'reserve');
    if (res.status === 201) {
      const first = declining ? DECLINING_CARD : card(id);
      let status = pay(res.json().id, first);
      if (declining && status === 'FAILED') {
        status = pay(res.json().id, card(id)); // the reservation came back: another card
        if (status === 'PAID') {
          retriesPaid.add(1);
        }
      }
      check(status, { 'order of seats resolved as paid': (s) => s === 'PAID' });
      if (status === 'PAID') {
        seatsPaid.add(quantity);
      }
      return true;
    }
    if (!expect(res, [409], 'reserve seats')) {
      return true;
    }
    seatConflicts.add(1);
    if (CROWD) {
      sleep(0.3 + Math.random() * 0.7);
    }
    const gone = res.json().unavailableSeatIds || seatIds;
    candidates = candidates.filter((s) => !gone.includes(s));
    if (candidates.length === 0) {
      return false;
    }
  }
  return false;
}

/** Buys places of the floor until it is full. */
function buyPlaces(data, id) {
  const quantity = 1 + Math.floor(Math.random() * 4);
  const res = post(`/api/events/${data.event}/reservations`, { zoneId: data.floor, quantity }, 'reserve');
  if (res.status === 409) {
    seatConflicts.add(1); // ZONE_FULL: normal once it is sold out
    return;
  }
  if (!expect(res, [201], 'reserve places')) {
    return;
  }
  const status = pay(res.json().id, card(id));
  check(status, { 'order of places resolved as paid': (s) => s === 'PAID' });
  if (status === 'PAID') {
    seatsPaid.add(quantity);
  }
}

export default function (data) {
  const id = __VU;
  http.get(`${BASE}/api/events`, { tags: { name: 'csrf' } }); // gives the XSRF-TOKEN cookie
  const login = post('/api/auth/login', { email: `load${id}@tikka.test`, password: PASSWORD }, 'login');
  if (!check(login, { 'logged in': (r) => r.status === 200 })) {
    unexpected.add(1);
    return;
  }
  // everybody waits for the same moment: the opening of the sale
  const wait = data.gun - Date.now();
  if (wait > 0) {
    sleep(wait / 1000);
  }
  if (CROWD) {
    sleep(Math.random() * 5);
  }
  if (!checkout(data.event)) {
    return;
  }
  if (id % 5 === 0 || !buySeats(data, id)) {
    buyPlaces(data, id);
  }
}

export function handleSummary(data) {
  const m = data.metrics;
  const count = (name) => (m[name] ? m[name].values.count : 0);
  const reserve = m['http_req_duration{name:reserve}'];
  const lines = [
    `profile: ${PROFILE}   buyers: ${BUYERS}   duration: ${(data.state.testRunDurationMs / 1000).toFixed(1)} s   requests: ${count('http_reqs')}`,
    `places paid: ${count('places_paid')}   conflicts (somebody was faster): ${count('seat_conflicts')}   paid after a rejected card: ${count('retries_paid')}   pay raced: ${count('pay_raced')}`,
  ];
  if (reserve) {
    const v = reserve.values;
    lines.push(`reserve (all answers): avg ${v.avg.toFixed(0)} ms   p90 ${v['p(90)'].toFixed(0)} ms   p95 ${v['p(95)'].toFixed(0)} ms   max ${v.max.toFixed(0)} ms`);
  }
  for (const name of ['login', 'pay', 'order']) {
    const other = m[`http_req_duration{name:${name}}`];
    if (other) {
      lines.push(`${name}: avg ${other.values.avg.toFixed(0)} ms   p95 ${other.values['p(95)'].toFixed(0)} ms`);
    }
  }
  lines.push('thresholds:');
  for (const [name, metric] of Object.entries(m)) {
    for (const [expression, result] of Object.entries(metric.thresholds || {})) {
      lines.push(`  ${result.ok ? 'ok  ' : 'FAIL'} ${name} ${expression}`);
    }
  }
  return {
    stdout: lines.join('\n') + '\n',
    [`/results/summary-${MODE}-${PROFILE}.json`]: JSON.stringify(data, null, 2),
  };
}
