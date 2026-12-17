# Demo script

About 3 minutes, one real phone, a laptop and a projector.

## Before you start

1. Start the stack: `docker compose up -d --build`. Or use a deployed server.
2. Open the map at `http://localhost:8080` on the projector.
3. On the phone, set the server to an address the phone can reach (your laptop's network address, or the deployed URL).
4. Tap **Set my area**, switch on **Demo mode**, then **Start watching for power cuts**.
5. Plug the phone into a charger.
6. Note your area code from the app, for example `kzf0tv`.

## The story

1. **The problem (30 seconds).** "When the power goes, the first thing everyone does is ask the WhatsApp group if it's just them. The official notice comes later, if at all."

2. **Background activity (30 seconds).** Run `java tools/simulator/Simulator.java demo`. Areas across Nairobi start turning amber and red as simulated phones lose power. Point out the toast when an outage is confirmed.

3. **Your phone (45 seconds).** Unplug the phone. Within a few seconds your area turns amber on the map: one phone is a suspicion, not an outage. Explain the Wi-Fi rule: in real life the app only counts it if the Wi-Fi dies too, which is why you're in demo mode.

4. **Neighbours (30 seconds).** Run `java tools/simulator/Simulator.java join <your area> 3`. Three more phones in your area lose power over a few seconds and the area turns red.

5. **Power back (30 seconds).** Plug the phone back in and run `java tools/simulator/Simulator.java restore <your area>`. The area clears. Open **History** to show it as a grey area on the map, with its duration and peak. Switch to **7 days** to show areas that lose power often.

6. **Under the hood (30 seconds).** Show the architecture diagram in the README: phone, Kafka keyed by area, idempotent consumers, Postgres. Mention privacy: only a 1 km area code leaves the phone.

## If something goes wrong

* **Area doesn't change.** Check the app's activity list. "Server unreachable" means the phone can't reach the server address.
* **Simulator errors.** Check the server is up with `curl localhost:8080/actuator/health`.
