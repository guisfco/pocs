import os
from pathlib import Path

import httpx
from dotenv import load_dotenv
from mcp.server.fastmcp import FastMCP

# Load .env from this file's folder, so it works whatever directory the server starts from
load_dotenv(Path(__file__).resolve().parent / ".env")

GEOCODE_URL = "https://geocode.maps.co/search"
WEATHER_URL = "https://api.open-meteo.com/v1/forecast"

mcp = FastMCP("check_weather")


def geocode(address: str) -> tuple[float, float] | None:
    """Convert a text address to (latitude, longitude), or None if not found."""
    api_key = os.environ.get("GEOCODE_API_KEY")
    if not api_key:
        raise RuntimeError("GEOCODE_API_KEY environment variable is not set")

    resp = httpx.get(
        GEOCODE_URL,
        params={"q": address, "limit": 1, "format": "json"},
        headers={"Authorization": f"Bearer {api_key}"},
        timeout=10,
    )
    resp.raise_for_status()
    results = resp.json()
    if not results:
        return None
    # geocode.maps.co returns lat and lon as strings
    return float(results[0]["lat"]), float(results[0]["lon"])


@mcp.tool()
def get_coordinates(location: str) -> dict[str, float]:
    """Gets the latitude and longitude for a specified address or place name."""
    coords = geocode(location)
    if coords is None:
        raise ValueError(f"Could not find a location matching '{location}'.")

    lat, lon = coords
    return {"latitude": lat, "longitude": lon}


@mcp.tool()
def get_weather(location: str) -> str:
    """Gets the current weather for a specified address or place name."""
    coords = geocode(location)
    if coords is None:
        return f"Could not find a location matching '{location}'."

    lat, lon = coords
    resp = httpx.get(
        WEATHER_URL,
        params={
            "latitude": lat,
            "longitude": lon,
            "current": "temperature_2m,relative_humidity_2m,wind_speed_10m",
            "temperature_unit": "celsius",
            "wind_speed_unit": "kmh",
        },
        timeout=10,
    )
    resp.raise_for_status()
    current = resp.json()["current"]

    return (
        f"Current weather in {location} ({lat:.4f}, {lon:.4f}) at {current['time']}: "
        f"temperature {current['temperature_2m']} °C, "
        f"humidity {current['relative_humidity_2m']}%, "
        f"wind {current['wind_speed_10m']} km/h."
    )


if __name__ == "__main__":
    mcp.run()
