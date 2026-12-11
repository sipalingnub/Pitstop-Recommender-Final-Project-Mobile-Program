// Vercel entry point: hands every request to the same HTTP server that `npm start` runs locally.
import { server } from "../server.mjs";

export default function handler(req, res) {
  server.emit("request", req, res);
}
