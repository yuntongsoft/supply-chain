<p align="center">
  <h1 align="center">供应链协同采购平台</h1>
  <p align="center">
    <strong>Supply Chain Collaborative Procurement Platform</strong>
  </p>
  <p align="center">
    <a href="#-contact">Contact</a> •
    <a href="#-live-demo">Demo</a> •
    <a href="#-features">Features</a> •
    <a href="#-tech-stack">Tech Stack</a> •
    <a href="#-project-structure">Structure</a> •
    <a href="#-quick-start">Deploy</a> •
    <a href="#-screenshots">Screenshots</a>
  </p>
</p>

---

An enterprise-grade supply chain collaborative procurement system built with Java 17 + Spring Boot 3 + Vue 3, comprising a backend service, admin dashboard, and WeChat Mini Program. Core functionality covers the full lifecycle of procurement orders: demand aggregation → inquiry & comparison → supplier quotation → purchase ordering → fulfillment tracking → exception alerting. Suitable for retail, F&B, manufacturing, and other enterprise procurement scenarios.

> **⚠️ Project Status**: Core features are implemented and running. Some features are still being iterated. Star ⭐ to follow updates — feedback and contributions are welcome!

---

## 📮 Contact

For technical exchange or trial consultation, add WeChat: `mtools123` (note: supply chain project)

![WeChat QR](docs/screenshots/wechat-qr.png)

---

## 🌐 Live Demo

### Admin Dashboard (PC)

🔗 URL: [https://scm.yuntongsoft.cn](https://scm.yuntongsoft.cn)

| Role | Account | Password |
|------|---------|----------|
| Admin | admin | admin123 |

### Supplier & Store Portal (Mobile)

🔗 URL: [https://app.yuntongsoft.cn](https://app.yuntongsoft.cn) ｜ Scan to access ↓

<p align="center">
  <img src="https://gitee.com/jianxun123/supply-chain/raw/main/docs/screenshots/app-qrcode.png" width="200" alt="Mobile QR Code">
</p>

| Role | Account | Password |
|------|---------|----------|
| Store | store_bj_cy | admin123 |
| Supplier | supp_xinyuan | admin123 |

> 💡 **Tip**: Demo data is reset periodically — feel free to explore. If the link doesn't open in WeChat, tap ⋯ → "Open in Browser".

---

## ✨ Features

### Procurement Collaboration
- **Smart Demand Aggregation** — Auto-consolidate requisitions from multiple stores, no more manual Excel merging
- **Inquiry Management** — One-click inquiry creation, multiple suppliers quote simultaneously
- **Quote Comparison** — Multi-dimensional comparison (price, lead time, historical fulfillment score), smart selection
- **Purchase Ordering** — Auto-generate purchase orders from selected quotes, end-to-end closed loop

### Fulfillment Monitoring
- **Full Traceability** — Real-time visibility at every step from order to delivery
- **Exception Alerting** — Auto-flag delays, quantity discrepancies, and other anomalies
- **Shipment Registration** — Suppliers register shipments with one tap via Mini Program

### Supplier Management
- **Supplier Onboarding** — Suppliers self-register and submit qualifications via Mini Program
- **Quote Response** — Suppliers fill out quotation forms online, respond to inquiries in real time
- **Fulfillment Scoring** — Auto-scoring based on historical delivery performance, aiding procurement decisions

### Admin Dashboard
- **Data Dashboard** — Visualize procurement trends, order status distribution, supplier rankings, etc.
- **Product Management** — Product info maintenance, category management
- **Store Management** — Multi-store coordination, requisition review
- **System Configuration** — User permissions, dictionary management, etc.

---

## 🛠 Tech Stack

### Backend
| Tech | Version | Description |
|------|---------|-------------|
| Java | 17 | LTS release |
| Spring Boot | 3.2.x | Enterprise framework |
| MyBatis Plus | 3.5.x | Enhanced ORM |
| Sa-Token | 1.37.x | Authentication & authorization |
| Knife4j | 4.5.x | API documentation |
| MySQL | 8.0+ | Relational database |
| Redis | 7.x | Cache & session |
| Hutool | 5.8.x | Utility library |
| Apache POI | 5.2.x | Excel import/export |
| X-File-Storage | 2.0.x | File storage |

### Admin Frontend
| Tech | Version | Description |
|------|---------|-------------|
| Vue | 3.4.x | Composition API |
| TypeScript | 5.4.x | Type safety |
| Element Plus | 2.6.x | UI component library |
| Vite | 5.2.x | Build tool |
| Pinia | 2.1.x | State management |
| Vue Router | 4.3.x | Router |
| ECharts | 5.5.x | Data visualization |

### Mobile (WeChat Mini Program)
| Tech | Description |
|------|-------------|
| UniApp | Cross-platform framework |
| WeChat Mini Program | Target platform |

---

## 📁 Project Structure

```
supply-chain/
├── supply-chain-backend/          # Backend service (Spring Boot)
│   ├── src/main/java/             # Java source
│   ├── src/main/resources/        # Configuration
│   ├── sql/                       # Database scripts
│   ├── Dockerfile                 # Backend image build
│   ├── docker-compose.yml         # Container orchestration
│   └── pom.xml
├── supply-chain-admin/            # Admin dashboard (Vue 3)
│   ├── src/                       # Frontend source
│   │   ├── api/                   # API requests
│   │   ├── components/            # Shared components
│   │   ├── layout/                # Layout components
│   │   ├── router/                # Route config
│   │   ├── store/                 # State management
│   │   ├── styles/                # Global styles
│   │   ├── utils/                 # Utilities
│   │   └── views/                 # Page views
│   ├── package.json
│   └── vite.config.ts
├── supply-chain-app/              # WeChat Mini Program (UniApp)
│   ├── pages/                     # Mini Program pages
│   │   ├── login/                 # Login
│   │   └── supplier/              # Supplier portal
│   │       ├── inquiry/           # Inquiry center
│   │       ├── quote/             # Quote submission
│   │       ├── fulfillment/       # Fulfillment mgmt
│   │       └── shipping/          # Shipment registration
│   ├── manifest.json
│   └── pages.json
├── docs/                          # Docs & screenshots
└── pom.xml                        # Maven parent POM
```

---

## 🚀 Quick Start

### Prerequisites

- JDK 17+
- Node.js 18+
- MySQL 8.0+
- Redis 7.0+
- Maven 3.8+
- pnpm (recommended) or npm

### Option 1: Docker Compose (Recommended)

```bash
# Clone the project
git clone https://gitee.com/jianxun123/supply-chain.git
cd supply-chain/supply-chain-backend

# Configure environment variables
cp .env.example .env
# Edit .env with your database password and other settings

# Start all services (MySQL + Redis + Backend)
docker-compose up -d
```

### Option 2: Local Development

**1. Initialize Database**

```bash
# Create database and import schema
mysql -u root -p < supply-chain-backend/sql/supply_chain.sql
```

**2. Start Backend**

```bash
cd supply-chain-backend

# Update database and Redis connection info in src/main/resources/application.yml

# Build and run
mvn clean package -DskipTests
java -jar target/supply-chain-backend.jar
```

API documentation available at: `http://localhost:8080/doc.html`

**3. Start Admin Frontend**

```bash
cd supply-chain-admin

# Install dependencies
pnpm install

# Update API address in .env.development

# Start dev server
pnpm dev
```

Frontend available at: `http://localhost:3000`

**4. Start WeChat Mini Program**

Open the `supply-chain-app` directory in HBuilderX, then run on the WeChat Mini Program simulator.

---

## 📷 Screenshots

### Admin Dashboard

| Data Dashboard | Requisition Review |
|:---:|:---:|
| ![Data Dashboard](docs/screenshots/ScreenShot_2026-06-13_092603_531.png) | ![Requisition Review](docs/screenshots/ScreenShot_2026-06-13_092625_066.png) |

| Requisition Detail | Inquiry Management |
|:---:|:---:|
| ![Requisition Detail](docs/screenshots/ScreenShot_2026-06-13_092640_257.png) | ![Inquiry Management](docs/screenshots/ScreenShot_2026-06-13_092719_328.png) |

| Quote Comparison | Fulfillment Tracking |
|:---:|:---:|
| ![Quote Comparison](docs/screenshots/ScreenShot_2026-06-13_092744_443.png) | ![Fulfillment Tracking](docs/screenshots/ScreenShot_2026-06-13_092807_210.png) |

| Exception Management | |
|:---:|:---:|
| ![Exception Management](docs/screenshots/ScreenShot_2026-06-13_092819_906.png) | |

### WeChat Mini Program (Supplier Portal)

| Login | Inquiry Center |
|:---:|:---:|
| ![Login](docs/screenshots/mini-login.jpg) | ![Inquiry Center](docs/screenshots/mini-inquiry.jpg) |

| Quote Submission | Fulfillment Mgmt |
|:---:|:---:|
| ![Quote Submission](docs/screenshots/mini-quote.jpg) | ![Fulfillment Mgmt](docs/screenshots/mini-fulfillment.jpg) |

| Shipment Registration | Profile |
|:---:|:---:|
| ![Shipment Registration](docs/screenshots/mini-shipping.jpg) | ![Profile](docs/screenshots/mini-profile.jpg) |

| Notifications | Agreement Signing |
|:---:|:---:|
| ![Notifications](docs/screenshots/mini-notification.jpg) | ![Agreement Signing](docs/screenshots/mini-agreement.jpg) |

---

## 📄 License

This project is licensed under the [Apache License 2.0](LICENSE).
