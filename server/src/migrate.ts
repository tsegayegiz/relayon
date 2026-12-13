import { loadConfig } from './config.js';
import { connect, migrate } from './db.js';

// `npm run migrate`: applies pending database migrations and exits (the server also does this on start).
const sql = connect(loadConfig().DATABASE_URL);
const applied = await migrate(sql);
console.log(applied.length ? `Applied: ${applied.join(', ')}` : 'Database is up to date');
await sql.end();
