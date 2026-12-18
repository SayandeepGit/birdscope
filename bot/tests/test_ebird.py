import unittest

import httpx

from bot.app.ebird import create_ebird_app


class TestEBird(unittest.IsolatedAsyncioTestCase):
    async def test_recent(self):
        requests = []

        def upstream(request):
            requests.append(request)
            self.assertEqual(request.headers["X-eBirdApiToken"], "dummy")
            self.assertEqual(request.url.params["back"], "14")
            self.assertEqual(request.url.params["dist"], "25")
            self.assertEqual(request.url.params["cat"], "species")
            return httpx.Response(200, json=[{"speciesCode": "example", "lat": 1, "lng": 2,
                                             "comName": "Test bird", "subId": "private"}])

        origin = "https://example.org"
        app = create_ebird_app("dummy", origin + "/birdscope", httpx.MockTransport(upstream))
        async with httpx.AsyncClient(transport=httpx.ASGITransport(app=app), base_url=origin) as client:
            url = "/recent?lat=17.45&lng=78.3&radius=25"
            self.assertEqual((await client.get(url)).status_code, 403)
            client.headers["origin"] = origin
            self.assertEqual((await client.get(url.replace("25", "51"))).status_code, 422)
            for _ in range(2):
                response = await client.get(url)
                self.assertEqual(response.status_code, 200)
                self.assertEqual(response.headers["access-control-allow-origin"], origin)
                self.assertNotIn("subId", response.json()[0])
                self.assertNotIn("lat", response.json()[0])
                self.assertNotIn("dummy", response.text)
            self.assertEqual(len(requests), 1)
