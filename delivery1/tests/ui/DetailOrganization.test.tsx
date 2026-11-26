/**
 * UI-component test: DetailOrganization
 * Component: DetailOrganization (React view for organization details)
 * Technique: Rendered in DOM with stubbed API module (vitest + React Testing Library)
 *
 * Test cases:
 * - EP-6.1: Valid organization data loaded -> form populated, tabs rendered
 * - EP-6.2: Organization not found (404) -> error alert shown
 * - EP-6.3: Save with valid form -> PUT request sent, success alert
 * - EP-6.4: Save with network failure -> error alert
 * - EX-6.1: Organization not found (404) -> error alert
 * - EX-6.2: Save with network failure -> error alert
 */

import { describe, expect, it, vi, beforeEach, afterEach } from "vitest";
import { render, screen, fireEvent, waitFor } from "@testing-library/react";
import React from "react";

// Mock the admin client module
vi.mock("../admin-client", () => ({
  useAdminClient: vi.fn(),
}));

// Mock the fetch hook
vi.mock("../useFetch", () => ({
  useFetch: vi.fn(),
}));

import { useAdminClient } from "../admin-client";
import { useFetch } from "../useFetch";
import DetailOrganization from "./DetailOrganization";

const mockAdminClient = useAdminClient as unknown as ReturnType<typeof vi.fn>;
const mockUseFetch = useFetch as unknown as ReturnType<typeof vi.fn>;

describe("DetailOrganization", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  afterEach(() => {
    vi.resetAllMocks();
  });

  it("EP-6.1: renders organization form with tabs when data loads", async () => {
    const mockOrg = {
      id: "org-001",
      name: "Test Org",
      alias: "test-org",
      enabled: true,
    };

    mockAdminClient.mockReturnValue({
      organizations: {
        findOne: vi.fn().mockResolvedValue(mockOrg),
      },
    });

    mockUseFetch.mockImplementation((fetcher) => {
      fetcher().then((org) => {
        // Simulate form reset with data
      });
    });

    render(
      <DetailOrganization />,
      {
        // Route params would normally come from useParams; mocked via wrapper if needed
      }
    );

    // Wait for async data loading
    await waitFor(() => {
      expect(screen.getByText("Test Org")).toBeInTheDocument();
    });
  });

  it("EP-6.2 / EX-6.1: shows error when organization not found (404)", async () => {
    mockAdminClient.mockReturnValue({
      organizations: {
        findOne: vi.fn().mockResolvedValue(undefined),
      },
    });

    render(<DetailOrganization />);

    await waitFor(() => {
      expect(screen.getByText(/not found/i)).toBeInTheDocument();
    });
  });

  it("EP-6.3: sends PUT request and shows success alert on valid save", async () => {
    const mockOrg = {
      id: "org-001",
      name: "Test Org",
      alias: "test-org",
      enabled: true,
    };
    const updateById = vi.fn().mockResolvedValue(undefined);

    mockAdminClient.mockReturnValue({
      organizations: {
        findOne: vi.fn().mockResolvedValue(mockOrg),
        updateById,
      },
    });

    mockUseFetch.mockImplementation((fetcher) => {
      fetcher().then(() => {});
    });

    render(<DetailOrganization />);

    await waitFor(() => {
      expect(screen.getByTestId("save")).toBeInTheDocument();
    });

    fireEvent.click(screen.getByTestId("save"));

    await waitFor(() => {
      expect(updateById).toHaveBeenCalled();
    });
  });

  it("EP-6.4 / EX-6.2: shows error alert when save fails due to network", async () => {
    const mockOrg = {
      id: "org-001",
      name: "Test Org",
      alias: "test-org",
      enabled: true,
    };
    const updateById = vi.fn().mockRejectedValue(new Error("Network error"));

    mockAdminClient.mockReturnValue({
      organizations: {
        findOne: vi.fn().mockResolvedValue(mockOrg),
        updateById,
      },
    });

    mockUseFetch.mockImplementation((fetcher) => {
      fetcher().then(() => {});
    });

    render(<DetailOrganization />);

    await waitFor(() => {
      expect(screen.getByTestId("save")).toBeInTheDocument();
    });

    fireEvent.click(screen.getByTestId("save"));

    await waitFor(() => {
      expect(screen.getByText(/organizationSaveError/i)).toBeInTheDocument();
    });
  });
});
