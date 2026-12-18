import { geocodePlace, reverseGeocode } from "../api.js";
import { icon } from "../icons.js";
import { navigate } from "../router.js";
import { addRecentLocation, getFavorites, getRecentLocations, setLastLocation, toggleFavorite } from "../storage.js";
import { coordinatePlace, debounce, escapeHtml } from "../utils.js";
import { setButtonLoading, toast } from "../ui.js";
import { speciesCard } from "../components/species-card.js";

const POPULAR_PLACES = [
  { name: "Kolkata, West Bengal, India", short: "Kolkata", lat: 22.56263, lng: 88.36304 },
  { name: "Seattle, Washington, United States", short: "Seattle", lat: 47.60621, lng: -122.33207 },
  { name: "London, England, United Kingdom", short: "London", lat: 51.5074, lng: -0.1278 },
  { name: "New York, New York, United States", short: "New York", lat: 40.7128, lng: -74.006 },
  { name: "Cape Town, Western Cape, South Africa", short: "Cape Town", lat: -33.9249, lng: 18.4241 },
  { name: "Singapore", short: "Singapore", lat: 1.3521, lng: 103.8198 },
];

function recentLocationsMarkup(locations) {
  if (!locations.length) return "";
  return `
    <div class="recent">
      <span class="recent-label">Recent</span>
      ${locations.map((location) => `
        <button class="chip" type="button" data-place
          data-name="${escapeHtml(location.name)}"
          data-lat="${location.lat}"
          data-lng="${location.lng}"
          data-radius="${location.radius || 25}">
          ${icon("pin", { size: 14 })}${escapeHtml(location.name)}
        </button>`).join("")}
    </div>`;
}

export function renderHome(container) {
  const recent = getRecentLocations();
  const favorites = getFavorites().slice(0, 4);
  document.title = "BirdScope — Discover the birds around you";

  container.innerHTML = `
    <div class="container">
      <section class="hero">
        <div class="hero-copy">
          <h1>Birds <em>near you</em></h1>
          <p class="lede">Explore local sightings, photos and seasonal patterns.</p>

          <form class="location-search" id="home-search" role="search" novalidate>
            <div class="search-field">
              <span class="search-icon">${icon("search", { size: 20 })}</span>
              <label class="sr-only" for="location-input">City, place or coordinates</label>
              <input id="location-input" type="text" placeholder="City or coordinates" autocomplete="off"
                role="combobox" aria-autocomplete="list" aria-controls="location-suggestions" aria-expanded="false" spellcheck="false">
              <div class="suggestions" id="location-suggestions" role="listbox" aria-label="Place suggestions" hidden></div>
            </div>
            <div class="search-actions">
              <label class="select-wrap">
                <span class="sr-only">Search radius</span>
                <select id="radius-select" aria-label="Search radius">
                  <option value="5">5 km</option>
                  <option value="10">10 km</option>
                  <option value="25" selected>25 km</option>
                  <option value="50">50 km</option>
                </select>
              </label>
              <button class="btn btn-primary" type="submit">
                <span class="btn-label">Explore</span>
                ${icon("arrowRight", { size: 17 })}
              </button>
            </div>
          </form>
          <div class="quick-places">
            <button class="btn btn-ghost" type="button" id="locate-btn">
              ${icon("locate", { size: 17 })}
              <span class="btn-label">Use my location</span>
            </button>
            ${POPULAR_PLACES.map((place) => `
              <button class="place-chip" type="button" data-place
                data-name="${escapeHtml(place.name)}"
                data-lat="${place.lat}"
                data-lng="${place.lng}">
                ${escapeHtml(place.short)}
              </button>`).join("")}
          </div>
          ${recentLocationsMarkup(recent)}
        </div>
      </section>

      ${favorites.length ? `
        <section class="favorites-preview" aria-labelledby="favorites-title">
          <div class="section-heading">
            <h2 id="favorites-title">Favorites</h2>
            <a class="section-link" href="#/favorites">View all →</a>
          </div>
          <div class="species-grid">${favorites.map(favorite => speciesCard(favorite, { location: favorite.location })).join("")}</div>
        </section>` : ""}
    </div>`;

  const form = container.querySelector("#home-search");
  const input = container.querySelector("#location-input");
  const suggestionsBox = container.querySelector("#location-suggestions");
  const radiusSelect = container.querySelector("#radius-select");
  const submitButton = form.querySelector('button[type="submit"]');
  const locateButton = container.querySelector("#locate-btn");

  let suggestions = [];
  let activeIndex = -1;
  let selected = null;
  let searchController = null;
  let alive = true;

  const hideSuggestions = () => {
    suggestionsBox.hidden = true;
    input.setAttribute("aria-expanded", "false");
    input.removeAttribute("aria-activedescendant");
    activeIndex = -1;
  };

  const renderSuggestions = () => {
    if (!suggestions.length) {
      suggestionsBox.innerHTML = `<div class="suggestion-empty">No places found. Try a city, town, or region.</div>`;
      suggestionsBox.hidden = false;
      input.setAttribute("aria-expanded", "true");
      return;
    }
    suggestionsBox.innerHTML = suggestions.map((place, index) => `
      <button class="suggestion ${index === activeIndex ? "is-active" : ""}" type="button" role="option"
        id="place-${index}" aria-selected="${index === activeIndex}" data-index="${index}">
        <span class="suggestion-main">${escapeHtml(place.shortName)}</span>
        <span class="suggestion-sub">${escapeHtml([place.admin1, place.country].filter(Boolean).join(", "))}</span>
      </button>`).join("");
    if (activeIndex >= 0) {
      input.setAttribute("aria-activedescendant", `place-${activeIndex}`);
      suggestionsBox.children[activeIndex]?.scrollIntoView({ block: "nearest" });
    }
    suggestionsBox.hidden = false;
    input.setAttribute("aria-expanded", "true");
  };

  const runSearch = debounce(async () => {
    const query = input.value.trim();
    if (query.length < 2) {
      suggestions = [];
      hideSuggestions();
      return;
    }
    searchController?.abort();
    searchController = new AbortController();
    try {
      const coords = coordinatePlace(query);
      if (coords?.error) {
        suggestionsBox.textContent = coords.error;
        suggestionsBox.hidden = false;
        input.setAttribute("aria-expanded", "true");
        return;
      }
      const matches = coords ? [coords] : await geocodePlace(query, searchController.signal);
      if (input.value.trim() !== query) return;
      suggestions = matches;
      if (!alive) return;
      selected = null;
      activeIndex = suggestions.length ? 0 : -1;
      renderSuggestions();
    } catch (error) {
      if (error.name !== "AbortError") {
        suggestions = [];
        suggestionsBox.innerHTML = `<div class="suggestion-empty">Could not search places right now. Check your connection.</div>`;
        suggestionsBox.hidden = false;
      }
    }
  }, 320);

  const chooseLocation = (place, radius) => {
    const location = {
      name: place.name,
      lat: Number(place.lat),
      lng: Number(place.lng),
      radius: Number(radius) || 25,
    };
    setLastLocation(location);
    navigate("/explore", {
      lat: location.lat,
      lng: location.lng,
      radius: location.radius,
      name: location.name,
    });
  };

  const submitSearch = async () => {
    runSearch.cancel();
    const radius = Number(radiusSelect.value) || 25;
    if (selected) {
      chooseLocation(selected, radius);
      return;
    }
    if (activeIndex >= 0 && suggestions[activeIndex]) {
      chooseLocation(suggestions[activeIndex], radius);
      return;
    }
    const query = input.value.trim();
    if (!query) {
      toast("Type a city or place to start exploring.", "error");
      input.focus();
      return;
    }

    const coords = coordinatePlace(query);
    if (coords?.error) return toast(coords.error, "error");
    if (coords) return chooseLocation(coords, radius);

    setButtonLoading(submitButton, true);
    searchController?.abort();
    searchController = new AbortController();
    try {
      const results = await geocodePlace(query, searchController.signal);
      if (!alive || input.value.trim() !== query) return;
      if (!results.length) {
        toast("No place found. Try a nearby city or a broader name.", "error");
        return;
      }
      chooseLocation(results[0], radius);
    } catch (error) {
      if (error.name !== "AbortError") toast("Could not reach the place search. Please try again.", "error");
    } finally {
      if (alive) setButtonLoading(submitButton, false);
    }
  };

  form.addEventListener("submit", (event) => {
    event.preventDefault();
    submitSearch();
  });

  input.addEventListener("input", () => {
    searchController?.abort();
    suggestions = [];
    hideSuggestions();
    selected = null;
    runSearch();
  });

  input.addEventListener("keydown", (event) => {
    if (suggestionsBox.hidden) {
      if (event.key === "ArrowDown" && input.value.trim().length >= 2) {
        event.preventDefault();
        runSearch();
      }
      return;
    }
    if (event.key === "ArrowDown") {
      event.preventDefault();
      activeIndex = Math.min(activeIndex + 1, suggestions.length - 1);
      renderSuggestions();
    } else if (event.key === "ArrowUp") {
      event.preventDefault();
      activeIndex = Math.max(activeIndex - 1, 0);
      renderSuggestions();
    } else if (event.key === "Enter") {
      if (activeIndex >= 0 && suggestions[activeIndex]) {
        event.preventDefault();
        selected = suggestions[activeIndex];
        chooseLocation(selected, Number(radiusSelect.value) || 25);
      }
    } else if (event.key === "Escape") {
      hideSuggestions();
    }
  });

  suggestionsBox.addEventListener("click", (event) => {
    const button = event.target.closest(".suggestion");
    if (!button) return;
    const place = suggestions[Number(button.dataset.index)];
    if (!place) return;
    selected = place;
    chooseLocation(place, Number(radiusSelect.value) || 25);
  });

  const onDocumentClick = (event) => {
    if (!form.contains(event.target)) hideSuggestions();
  };
  document.addEventListener("click", onDocumentClick);

  const onHomeClick = (event) => {
    const placeButton = event.target.closest("[data-place]");
    if (placeButton) {
      const radius = Number(placeButton.dataset.radius || radiusSelect.value) || 25;
      radiusSelect.value = String(radius);
      chooseLocation(
        {
          name: placeButton.dataset.name,
          lat: Number(placeButton.dataset.lat),
          lng: Number(placeButton.dataset.lng),
        },
        radius,
      );
      return;
    }

    const favoriteButton = event.target.closest(".favorite-toggle");
    if (favoriteButton) {
      event.preventDefault();
      const favorite = favorites.find((item) => Number(item.id) === Number(favoriteButton.dataset.favoriteId));
      if (favorite) {
        const saved = toggleFavorite(favorite, favorite.location);
        favoriteButton.classList.toggle("is-favorite", saved);
        favoriteButton.setAttribute("aria-pressed", String(saved));
        toast(saved ? `Saved ${favorite.commonName} to favorites.` : `Removed ${favorite.commonName} from favorites.`, saved ? "success" : "info", 2600);
      }
    }
  };
  container.addEventListener("click", onHomeClick);

  locateButton.addEventListener("click", () => {
    if (!navigator.geolocation) {
      toast("This browser does not support location access. Search for a place instead.", "error");
      return;
    }
    setButtonLoading(locateButton, true);
    navigator.geolocation.getCurrentPosition(
      async (position) => {
        const lat = position.coords.latitude;
        const lng = position.coords.longitude;
        let name = `My location (${lat.toFixed(3)}, ${lng.toFixed(3)})`;
        try {
          const place = await reverseGeocode(lat, lng);
          name = place.name;
        } catch {
          /* coordinates are enough */
        }
        if (!alive) return;
        const radius = Number(radiusSelect.value) || 25;
        const location = { name, lat, lng, radius };
        addRecentLocation(location);
        setLastLocation(location);
        navigate("/explore", { lat, lng, radius, name });
      },
      (error) => {
        if (!alive) return;
        setButtonLoading(locateButton, false);
        const message = error.code === error.PERMISSION_DENIED
          ? "Location permission was denied. Search for a place instead."
          : "Could not get your location. Try searching for a place.";
        toast(message, "error");
      },
      { enableHighAccuracy: false, timeout: 12000, maximumAge: 300000 },
    );
  });

  return () => {
    alive = false;
    searchController?.abort();
    runSearch.cancel();
    document.removeEventListener("click", onDocumentClick);
    container.removeEventListener("click", onHomeClick);
  };
}
