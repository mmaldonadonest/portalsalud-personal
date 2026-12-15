# Guía de estilo: login, menú, header y footer del Portal Salud (EMLE)

Referencia para replicar la apariencia del Portal de Salud Ocupacional (EMLE) en otro sistema de demostración.
Se describe el **skin «Onest»**, que es el que ve el usuario por defecto.

> **Origen.** El portal usa el tema comercial *Dashbyte* (Themepixels, Bootstrap 5) más dos hojas propias:
> `onest-brand.css` (colores corporativos) y `onest-skin.css` (ONEST Digital Design System v1.0).
> **El tema es de licencia pagada: no se copia `style.min.css` al otro sistema.** Esta guía trae las medidas
> y colores para reproducir el resultado con Bootstrap 5 puro (sección 7).

---

## 1. Fundamentos

### 1.1 Librerías

| Recurso | Uso |
|---|---|
| Bootstrap 5 (CSS + `bootstrap.bundle.min.js`) | Rejilla, dropdowns, alertas, botones |
| Remix Icon (`remixicon.css`) | Todos los íconos (`ri-*-line`) |
| Google Fonts: **Montserrat** 600/700 | Títulos, marca, `.card-title` |
| Google Fonts: **Inter** 400/500/600 | Texto general |

```html
<link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Montserrat:wght@600;700&family=Inter:wght@400;500;600&display=swap">
```

### 1.2 Colores (tokens)

| Token | Valor | Uso |
|---|---|---|
| `--onest-blue-900` | `#003E75` | Azul institucional oscuro: parte alta del sidebar, nombre «EMLE», hover de botón |
| `--onest-blue-700` | `#00549E` | **Primario**: botones, links, foco |
| `--onest-blue-500` | `#1677BD` | Info, resaltado del menú activo |
| `--onest-blue-300` | `#4FA8E0` | Hover de pestañas |
| `--onest-blue-100` | `#EAF3FA` | Fondos suaves activos |
| `--onest-blue` (login) | `#0057A8` | Botón «Entrar», raya de la marca |
| `--onest-green-700` | `#2B9138` | Acento del ítem activo, éxito |
| `--onest-green-500` | `#39B54A` | Raya verde del menú activo, botón éxito |
| `--onest-gray-950` | `#20252B` | Texto principal |
| `--onest-gray-700` | `#475467` | Texto secundario |
| `--onest-gray-500` | `#667085` | Texto tenue |
| `--onest-gray-200` | `#E1E6EB` | Bordes |
| Fondo de página | `#F5F7F9` | `body` |
| Pie del sidebar | `#0b1c30` | Bloque de usuario |
| Base del sidebar | `#050d1a` | Parte baja del degradado |

Regla de color: **el azul domina, el verde es solo un detalle** (ítem activo o «confirmar»). Los estados
(error rojo `#D92D20`, advertencia `#F59E0B`, éxito `#22A447`) **conservan su color semántico**: no se
pintan del azul de la marca.

### 1.3 Radios y sombras

- Radios: 6 px (`sm`: links del menú), 8 px (`md`: botones e inputs), 12 px (`lg`: tarjetas).
- Tarjeta: `border: 1px solid #E1E6EB; border-radius: 12px; box-shadow: 0 2px 8px rgba(0,0,0,.06)`.
- Foco de inputs: `border-color: #00549E; box-shadow: 0 0 0 3px rgba(0,84,158,.12)`.

---

## 2. Login

### 2.1 Distribución

Pantalla completa (`100vh`) dividida en dos columnas:

| Ancho | Columna izquierda (formulario) | Columna derecha (carrusel) |
|---|---|---|
| < 992 px | 100 % (o 7/12 en `md`) | **oculta** |
| ≥ 992 px | 5/12 | 7/12 |
| ≥ 1200 px | 4/12 | 8/12 |

Clases Bootstrap: `col-md-7 col-lg-5 col-xl-4` para el formulario y `col d-none d-lg-block` para el carrusel.
El formulario va centrado vertical y horizontalmente en una tarjeta **sin borde ni sombra** de 380 px de
ancho sobre fondo blanco.

### 2.2 Columna del formulario (de arriba abajo)

1. **Logo** Onest Smart Logistics: `max-height: 48px`, margen inferior grande (`mb-5`).
2. **Marca EMLE**: bloque con raya izquierda azul.
   - «EMLE»: `2.1rem`, peso 800, `letter-spacing: .14em`, color `#003E75`.
   - «Portal de / Salud Ocupacional» (dos renglones): `.78rem`, peso 600, MAYÚSCULAS,
     `letter-spacing: .12em`, color `#344054`.
   - Contenedor: `border-left: 4px solid #0057A8; padding-left: 14px; gap: 14px`.
3. **Título** «Iniciar sesión»: 24 px, peso 400, `letter-spacing: -0.5px`, color `#212830`
   (Montserrat en el skin Onest).
4. **Texto de bienvenida**: color `#6e7985`. «Bienvenido nuevamente. Ingresa tu usuario o correo y
   contraseña para continuar.»
5. **Alertas** (solo la que aplique), arriba del formulario:
   - rojo `alert-danger`: «Credenciales inválidas. Verifica tus datos.» y «Tu usuario está bloqueado…»;
   - verde `alert-success`: «Tu sesión ha finalizado correctamente.»;
   - amarillo `alert-warning`: sesión expirada por inactividad, sesión terminada, página caducada y
     usuario sin rol.
6. **Campos** (etiqueta 13 px peso 500, separación `mb-4`):
   - «Usuario o correo» (`autocomplete="username"`).
   - «Contraseña», con el link «¿Olvidaste tu contraseña?» alineado a la derecha **en el mismo renglón de
     la etiqueta** (`d-flex justify-content-between`).
7. **Botón «Entrar»**: ancho completo, fondo `#0057A8`, hover `#004080`, foco con anillo
   `0 0 0 .25rem rgba(0,87,168,.25)`.

Padding de la tarjeta: 30 px a los lados; el encabezado no lleva línea divisoria.

### 2.3 Columna del carrusel (solo escritorio)

- Alto `100vh`, `overflow: hidden`, `position: relative`.
- **Marca flotante** arriba a la izquierda (`top: 44px; left: 52px`), en blanco:
  «EMLE» `2.6rem` peso 800 `letter-spacing: .16em`, y a la derecha «Portal de / Salud Ocupacional»
  `.8rem` MAYÚSCULAS con raya izquierda `2px solid rgba(255,255,255,.7)` y `padding-left: 16px`.
- **3 diapositivas** con fondo fotográfico (`background-size: cover`) que se cruzan por opacidad
  (`transition: opacity 1s ease-in-out`) cada **5 segundos**.
- Cada diapositiva lleva un **velo en degradado a 135°** de azul corporativo a negro:

  | Diapositiva | Velo | Título | Texto |
  |---|---|---|---|
  | 1 | `rgba(0,87,168,.65)` → `rgba(0,0,0,.3)` | Tu salud, en tus manos | Accede a tu historial clínico y citas médicas desde cualquier lugar. |
  | 2 | `rgba(0,64,128,.65)` → `rgba(0,0,0,.3)` | Seguimiento continuo | Monitorea tus indicadores de salud y recibe alertas personalizadas. |
  | 3 | `rgba(26,114,196,.65)` → `rgba(0,0,0,.3)` | Privacidad garantizada | Tu información médica protegida con los más altos estándares de seguridad. |

- Texto de la diapositiva: abajo (`bottom: 80px`, `padding: 0 48px`), blanco con
  `text-shadow: 0 1px 4px rgba(0,0,0,.45)`; título `1.75rem` peso 700, texto `1rem` opacidad .9.
- **Puntos** centrados abajo (`bottom: 32px`): círculos de 8 px, `rgba(255,255,255,.5)`; el activo en
  blanco sólido; separación 8 px. Al dar clic en un punto se cambia de diapositiva y se reinicia el reloj.
- Accesibilidad: `aria-live="polite"` en el contenedor, `role="tab"`/`aria-selected` en los puntos y el
  avance automático **se pausa cuando el foco del teclado está dentro** del carrusel.
- Si el JavaScript falla, se queda fija la primera diapositiva y el login sigue funcionando.

---

## 3. Estructura general de las páginas internas

```
┌───────────────┬──────────────────────────────────────────────────┐
│  SIDEBAR      │  HEADER (fijo, 72 px, blanco, sombra)            │
│  250 px fijo  ├──────────────────────────────────────────────────┤
│  degradado    │                                                  │
│  navy         │  CONTENIDO (.main, fondo #F5F7F9, padding 16-24) │
│               │                                                  │
│               │  ─────────────────────────────────────────────── │
│  [usuario]    │  FOOTER (pegado al fondo si hay poco contenido)  │
└───────────────┴──────────────────────────────────────────────────┘
```

- Escritorio (≥ 992 px): el sidebar queda fijo a la izquierda; header y contenido empiezan después de él.
- Móvil y tableta (< 992 px): el sidebar se esconde a la izquierda y lo abre el botón de hamburguesa
  del header.
- El contenido arranca 72 px abajo (`margin-top: 72px`) para no quedar debajo del header fijo.

---

## 4. Menú lateral (sidebar)

### 4.1 Contenedor

- Ancho **250 px**, alto `100vh`, `position: fixed`, `z-index: 1000`.
- Fondo: **degradado vertical** `linear-gradient(0deg, #050d1a 0%, #003E75 100%)`, casi negro abajo y
  azul institucional arriba.

### 4.2 Cabecera del sidebar (logo)

- Alto **72 px** (igual que el header, para que las dos líneas inferiores coincidan), `padding: 0 20px`,
  contenido centrado verticalmente.
- **Franja blanca** (`background: #fff; border-bottom: 1px solid #E1E6EB`): el logo trae texto azul
  marino y verde, y sobre el fondo oscuro se perdería.
- Logo `max-height: 40px`; lleva a la página de inicio.

### 4.3 Grupos y opciones

- Cada **grupo** tiene un título clicable que lo abre y lo cierra:
  11 px, MAYÚSCULAS, blanco, `letter-spacing: .08em`, `padding: 12px 20px`.
  Grupos del portal: *Portal Salud*, *Exámenes*, *Carga de datos*, *Análisis*, *Administración*.
- Entre grupos hay una línea muy tenue: `border-bottom: 1px solid rgba(255,255,255,.08)`.
- Solo se abre **el grupo de la página activa**; los demás aparecen cerrados.
- Los grupos y opciones **se muestran según el rol** del usuario; lo que no le toca no se pinta.
- **Opción** (`.nav-link`): ícono Remix de 20 px con 12 px de separación más el texto; texto blanco,
  `padding: 8px 20px`, `margin: 1px 10px`, `border-radius: 6px`, transición de 0.15 s.
  - Hover: fondo `rgba(255,255,255,.06)`.
  - **Activa**: fondo en degradado horizontal
    `linear-gradient(90deg, rgba(22,119,189,.35) 0%, rgba(22,119,189,.12) 100%)`
    y una **raya verde de 2 px a la izquierda**: `box-shadow: inset 2px 0 0 #39B54A`.
- **Subtítulos dentro de un grupo** (en *Análisis*: Morbilidad, Clínico, Control, Sistema): no son links;
  11 px, peso 600, MAYÚSCULAS, `letter-spacing: .04em`, color gris `#9aa5b1`,
  `padding: .75rem 1.25rem .25rem`.
- **Submenú** (en *Expediente General*): sub-opciones en blanco con una viñeta a la izquierda
  (`rgba(255,255,255,.5)`). La activa va en verde `#2B9138`, peso 500, con un degradado blanco tenue
  `linear-gradient(90deg, rgba(255,255,255,.14), transparent)`.

### 4.4 Pie del sidebar (usuario)

- Bloque fijo abajo, fondo `#0b1c30`, borde `rgba(255,255,255,.1)`, **sin sombra**.
- Renglón de 64 px: avatar redondo, nombre del usuario en blanco cortado con «…» si no cabe (el rol va en
  el *tooltip*) y una flecha `ri-arrow-down-s-line` a la derecha.
- La flecha despliega hacia arriba un menú con una sola opción: «Cerrar sesión»
  (`ri-logout-box-r-line`). El menú plegado queda escondido 56 px por debajo del borde.
- Links del menú en blanco; hover con fondo `rgba(255,255,255,.1)`.
- Si la foto del usuario no carga, se muestra una silueta gris genérica, nunca una imagen rota.

---

## 5. Header superior

- **Fijo** arriba, alto **72 px**, fondo **blanco**, `z-index: 800`; en escritorio empieza a la derecha del
  sidebar. Padding horizontal de 16 px (24 px en ≥ 992 px).
- Sombra reforzada para separarlo del contenido:
  `box-shadow: 0 2px 4px rgba(16,30,54,.08), 0 8px 16px rgba(16,30,54,.06)`.
- El header **no lleva color de marca**: la identidad visual se concentra en el sidebar.

Elementos de izquierda a derecha:

| # | Elemento | Detalle |
|---|---|---|
| 1 | Hamburguesa | `ri-menu-2-fill`; abre y cierra el sidebar |
| 2 | Buscador | Píldora gris `#f3f5f9`, radio 6 px, sin borde; placeholder «Buscar por NSS…»; lupa `ri-search-line` a la derecha. Ocupa el espacio libre (`me-auto`). **Al enfocarlo no se dibuja borde ni anillo en el input.** |
| 3 | Ajustes | Engrane `ri-settings-3-line` con el menú «Skin Mode» (Light, Dark u Onest; Onest es el predeterminado). Opcional para el demo. |
| 4 | Ayuda | Botón píldora con contorno azul (`btn-outline-primary rounded-pill`), ícono `ri-question-line` y el texto «Ayuda», que solo se ve en ≥ 768 px |
| 5 | Notificaciones | Campana `ri-notification-3-line` con contador; menú con título, lista, «Sin notificaciones por mostrar.» y «Marcar todas como leídas» |
| 6 | Aviso de firma | Botón amarillo `btn-warning` «Activa tu firma», solo cuando aplica |
| 7 | Perfil | Avatar redondo con punto verde de «en línea». Despliega un avatar grande, nombre en negrita, rol en gris, una línea y las opciones «Mi firma digitalizada» y «Cerrar sesión» |

Separación entre los íconos de la derecha: 16 px (24 px en ≥ 1200 px). Todos los menús se abren alineados
a la derecha (`dropdown-menu-end`).

---

## 6. Footer

- Va **al final del contenido**, no fijo. Si la página es corta, se queda pegado a la base de la pantalla
  (`.main` en columna flex y el footer con `margin-top: auto`); si es larga, fluye normal.
- Línea superior `1px solid rgba(226,229,236,.6)`, `padding-top: 20px`, texto 13 px color `#6e7985`.
- Dos extremos (`display:flex; justify-content: space-between`):
  - izquierda: «© 2026. Portal Salud Personal.», con el año y el nombre del sistema dinámicos;
  - derecha: link «Onest Logistics» a `https://onestlogistics.com/` (en pestaña nueva, `rel="noopener"`).
- Ojo: si se usa `span` anidados para el año y el nombre, deben quedar **en línea**. El tema original los
  partía en renglones distintos y se corrigió con `.main-footer > span span { display: inline; }`.

---

## 7. Plantilla mínima para el demo (Bootstrap 5, sin el tema comprado)

### 7.1 CSS

```css
:root{
  --onest-blue-900:#003E75; --onest-blue-700:#00549E; --onest-blue-500:#1677BD;
  --onest-blue:#0057A8;     --onest-blue-dark:#004080;
  --onest-green-700:#2B9138; --onest-green-500:#39B54A;
  --onest-gray-950:#20252B; --onest-gray-200:#E1E6EB;
  --sidebar-w:250px; --header-h:72px;
}
body{margin:0;background:#F5F7F9;color:var(--onest-gray-950);font-family:"Inter",Arial,sans-serif;}
h1,h2,h3,.card-title,.brand{font-family:"Montserrat",Arial,sans-serif;}
a{color:var(--onest-blue-700);} a:hover{color:var(--onest-blue-900);}
.btn-primary{--bs-btn-bg:var(--onest-blue-700);--bs-btn-border-color:var(--onest-blue-700);
  --bs-btn-hover-bg:var(--onest-blue-900);--bs-btn-hover-border-color:var(--onest-blue-900);border-radius:8px;}
.form-control:focus,.form-select:focus{border-color:var(--onest-blue-700);box-shadow:0 0 0 3px rgba(0,84,158,.12);}
.card{border:1px solid var(--onest-gray-200);border-radius:12px;box-shadow:0 2px 8px rgba(0,0,0,.06);}

/* ---------- Login ---------- */
.login{min-height:100vh;}
.login .col-form{display:flex;align-items:center;justify-content:center;background:#fff;min-height:100vh;}
.login .card-sign{width:380px;max-width:100%;border:0;box-shadow:none;padding:30px;}
.emle-marca{display:flex;align-items:center;gap:14px;margin:0 0 2rem;padding-left:14px;border-left:4px solid var(--onest-blue);}
.emle-nombre{font-size:2.1rem;font-weight:800;letter-spacing:.14em;color:var(--onest-blue-900);line-height:1;}
.emle-desc{font-size:.78rem;font-weight:600;text-transform:uppercase;letter-spacing:.12em;color:#344054;line-height:1.35;}
.login .card-title{font-size:24px;font-weight:400;letter-spacing:-.5px;color:#212830;margin-bottom:8px;}
.login .card-text{color:#6e7985;}
.login .form-label{font-weight:500;font-size:.8125rem;}
.btn-sign{width:100%;background:var(--onest-blue);border-color:var(--onest-blue);color:#fff;}
.btn-sign:hover{background:var(--onest-blue-dark);border-color:var(--onest-blue-dark);color:#fff;}
.btn-sign:focus{box-shadow:0 0 0 .25rem rgba(0,87,168,.25);}
.auth-carousel{position:relative;height:100vh;overflow:hidden;}
.auth-slide{position:absolute;inset:0;background-size:cover;background-position:center;opacity:0;transition:opacity 1s ease-in-out;}
.auth-slide.active{opacity:1;}
.auth-slide-overlay{position:absolute;inset:0;}
#authSlide0 .auth-slide-overlay{background:linear-gradient(135deg,rgba(0,87,168,.65),rgba(0,0,0,.3));}
#authSlide1 .auth-slide-overlay{background:linear-gradient(135deg,rgba(0,64,128,.65),rgba(0,0,0,.3));}
#authSlide2 .auth-slide-overlay{background:linear-gradient(135deg,rgba(26,114,196,.65),rgba(0,0,0,.3));}
.auth-slide-content{position:absolute;bottom:80px;left:0;right:0;padding:0 48px;color:#fff;text-shadow:0 1px 4px rgba(0,0,0,.45);}
.auth-slide-content h2{font-size:1.75rem;font-weight:700;margin-bottom:.5rem;}
.auth-slide-content p{font-size:1rem;opacity:.9;margin:0;}
.auth-marca{position:absolute;top:44px;left:52px;z-index:5;color:#fff;display:flex;align-items:center;gap:16px;}
.auth-marca .n{font-size:2.6rem;font-weight:800;letter-spacing:.16em;line-height:1;}
.auth-marca .d{font-size:.8rem;font-weight:600;text-transform:uppercase;letter-spacing:.14em;line-height:1.4;
  padding-left:16px;border-left:2px solid rgba(255,255,255,.7);}
.carousel-dots{position:absolute;bottom:32px;left:0;right:0;display:flex;justify-content:center;gap:8px;}
.carousel-dot{width:8px;height:8px;border-radius:50%;border:0;padding:0;background:rgba(255,255,255,.5);cursor:pointer;transition:background .3s;}
.carousel-dot.active{background:#fff;}

/* ---------- Sidebar ---------- */
.sidebar{position:fixed;top:0;bottom:0;left:0;width:var(--sidebar-w);z-index:1000;display:flex;flex-direction:column;
  background:linear-gradient(0deg,#050d1a 0%,var(--onest-blue-900) 100%);transition:left .25s;}
.sidebar-header{height:var(--header-h);padding:0 20px;display:flex;align-items:center;background:#fff;border-bottom:1px solid var(--onest-gray-200);}
.sidebar-header img{max-height:40px;width:auto;}
.sidebar-body{flex:1;overflow-y:auto;padding:10px 0;}
.nav-group{border-bottom:1px solid rgba(255,255,255,.08);padding-bottom:6px;}
.nav-label{display:block;padding:12px 20px;font-size:11px;text-transform:uppercase;letter-spacing:.08em;color:#fff;text-decoration:none;cursor:pointer;}
.nav-group:not(.show) .nav-sidebar{display:none;}
.nav-sidebar{list-style:none;margin:0;padding:0;}
.nav-sidebar .nav-link{display:flex;align-items:center;gap:12px;padding:8px 20px;margin:1px 10px;border-radius:6px;
  color:#fff;text-decoration:none;transition:background-color .15s,color .15s;}
.nav-sidebar .nav-link i{font-size:20px;width:18px;line-height:1;opacity:.95;}
.nav-sidebar .nav-link:hover{background:rgba(255,255,255,.06);color:#fff;}
.nav-sidebar .nav-link.active{background:linear-gradient(90deg,rgba(22,119,189,.35) 0%,rgba(22,119,189,.12) 100%);
  box-shadow:inset 2px 0 0 var(--onest-green-500);color:#fff;}
.nav-group-sub{display:block;padding:.75rem 1.25rem .25rem;font-size:.6875rem;font-weight:600;text-transform:uppercase;letter-spacing:.04em;color:#9aa5b1;}
.sidebar-footer{background:#0b1c30;border-top:1px solid rgba(255,255,255,.1);}
.sidebar-footer-top{height:64px;display:flex;align-items:center;gap:10px;padding:0 12px 0 15px;}
.sidebar-footer-top img{width:36px;height:36px;border-radius:50%;object-fit:cover;}
.sidebar-footer-top h6{margin:0;flex:1;min-width:0;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;}
.sidebar-footer-top h6 a,.sidebar-footer-top .toggle{color:#fff;text-decoration:none;}
.sidebar-footer-menu{display:none;padding:6px 10px 10px;}
.sidebar.footer-menu-show .sidebar-footer-menu{display:block;}
.sidebar-footer-menu a{display:flex;gap:8px;padding:6px 10px;border-radius:6px;color:#fff;text-decoration:none;}
.sidebar-footer-menu a:hover{background:rgba(255,255,255,.1);}

/* ---------- Header ---------- */
.header-main{position:fixed;top:0;right:0;left:var(--sidebar-w);height:var(--header-h);z-index:800;
  display:flex;align-items:center;gap:16px;padding:0 24px;background:#fff;border-bottom:1px solid #f3f5f9;
  box-shadow:0 2px 4px rgba(16,30,54,.08),0 8px 16px rgba(16,30,54,.06);transition:left .25s;}
.header-main .menu-link{font-size:22px;color:#41505f;}
.form-search{display:flex;align-items:center;width:260px;margin-right:auto;padding:3px 10px;border-radius:6px;background:#f3f5f9;}
.form-search .form-control{border:0;background:transparent;box-shadow:none;outline:none;}
.form-search i{cursor:pointer;color:#6e7985;}
.header-main .dropdown-link{position:relative;font-size:20px;color:#41505f;text-decoration:none;}
.avatar{position:relative;width:36px;height:36px;}
.avatar img{width:100%;height:100%;border-radius:50%;object-fit:cover;}
.avatar.online::after{content:"";position:absolute;right:0;bottom:0;width:9px;height:9px;border-radius:50%;
  background:#22A447;border:2px solid #fff;}

/* ---------- Contenido y footer ---------- */
.main{margin-left:var(--sidebar-w);margin-top:var(--header-h);min-height:calc(100vh - var(--header-h));
  padding:24px;display:flex;flex-direction:column;transition:margin-left .25s;}
.main-footer{margin-top:auto;padding-top:20px;border-top:1px solid rgba(226,229,236,.6);
  display:flex;justify-content:space-between;align-items:center;font-size:.8125rem;color:#6e7985;}
.main-footer > span span{display:inline;}

/* ---------- Móvil y tableta ---------- */
@media (max-width:991.98px){
  .sidebar{left:calc(-1 * var(--sidebar-w));}
  body.sidebar-show .sidebar{left:0;box-shadow:4px 0 16px rgba(0,0,0,.25);}
  .header-main{left:0;padding:0 16px;}
  .main{margin-left:0;padding:16px;}
  .form-search{width:auto;flex:1;}
}
```

### 7.2 HTML del login

```html
<body>
<div class="row g-0 login">
  <div class="col-md-7 col-lg-5 col-xl-4 col-form">
    <div class="card card-sign">
      <a href="/login" class="d-inline-block mb-5"><img src="img/logo.png" alt="Logo" style="max-height:48px"></a>
      <div class="emle-marca">
        <span class="emle-nombre">EMLE</span>
        <span class="emle-desc">Portal de<br>Salud Ocupacional</span>
      </div>
      <h3 class="card-title">Iniciar sesión</h3>
      <p class="card-text mb-4">Bienvenido nuevamente. Ingresa tu usuario o correo y contraseña para continuar.</p>
      <!-- <div class="alert alert-danger">Credenciales inválidas. Verifica tus datos.</div> -->
      <form action="/login" method="post">
        <div class="mb-4">
          <label class="form-label" for="username">Usuario o correo</label>
          <input id="username" name="username" class="form-control" placeholder="Ingresa tu usuario o correo" autocomplete="username" required>
        </div>
        <div class="mb-4">
          <label class="form-label d-flex justify-content-between" for="password">
            Contraseña <a href="#">¿Olvidaste tu contraseña?</a>
          </label>
          <input id="password" name="password" type="password" class="form-control" placeholder="Ingresa tu contraseña" autocomplete="current-password" required>
        </div>
        <button class="btn btn-sign" type="submit">Entrar</button>
      </form>
    </div>
  </div>
  <div class="col d-none d-lg-block">
    <div class="auth-carousel" id="authCarousel" aria-live="polite" aria-label="Carrusel informativo">
      <div class="auth-marca" aria-hidden="true"><span class="n">EMLE</span><span class="d">Portal de<br>Salud Ocupacional</span></div>
      <div class="auth-slide active" id="authSlide0" style="background-image:url('img/bg1.jpg')">
        <div class="auth-slide-overlay"></div>
        <div class="auth-slide-content"><h2>Tu salud, en tus manos</h2><p>Accede a tu historial clínico y citas médicas desde cualquier lugar.</p></div>
      </div>
      <div class="auth-slide" id="authSlide1" style="background-image:url('img/bg2.jpg')">
        <div class="auth-slide-overlay"></div>
        <div class="auth-slide-content"><h2>Seguimiento continuo</h2><p>Monitorea tus indicadores de salud y recibe alertas personalizadas.</p></div>
      </div>
      <div class="auth-slide" id="authSlide2" style="background-image:url('img/bg3.jpg')">
        <div class="auth-slide-overlay"></div>
        <div class="auth-slide-content"><h2>Privacidad garantizada</h2><p>Tu información médica protegida con los más altos estándares de seguridad.</p></div>
      </div>
      <div class="carousel-dots" role="tablist">
        <button class="carousel-dot active" type="button" role="tab" aria-selected="true"  aria-label="Diapositiva 1" data-index="0"></button>
        <button class="carousel-dot"        type="button" role="tab" aria-selected="false" aria-label="Diapositiva 2" data-index="1"></button>
        <button class="carousel-dot"        type="button" role="tab" aria-selected="false" aria-label="Diapositiva 3" data-index="2"></button>
      </div>
    </div>
  </div>
</div>
<script>
(function () {
  var c = document.getElementById('authCarousel'); if (!c) return;
  var s = c.querySelectorAll('.auth-slide'), d = c.querySelectorAll('.carousel-dot'), i = 0, pausa = false, t;
  function ir(n) {
    s[i].classList.remove('active'); d[i].classList.remove('active'); d[i].setAttribute('aria-selected', 'false');
    i = (n + s.length) % s.length;
    s[i].classList.add('active'); d[i].classList.add('active'); d[i].setAttribute('aria-selected', 'true');
  }
  function reloj() { clearInterval(t); t = setInterval(function () { if (!pausa) ir(i + 1); }, 5000); }
  d.forEach(function (b) { b.addEventListener('click', function () { ir(+b.dataset.index); reloj(); }); });
  c.addEventListener('focusin', function () { pausa = true; });
  c.addEventListener('focusout', function () { pausa = false; });
  reloj();
}());
</script>
</body>
```

### 7.3 HTML del layout interno (sidebar + header + footer)

```html
<body>
<aside class="sidebar" id="sidebar">
  <div class="sidebar-header"><a href="/home"><img src="img/logo.png" alt="Logo"></a></div>
  <div class="sidebar-body">
    <div class="nav-group show">
      <a class="nav-label">Portal Salud</a>
      <ul class="nav-sidebar">
        <li><a href="/nss" class="nav-link active"><i class="ri-user-search-line"></i><span>Búsqueda NSS</span></a></li>
      </ul>
    </div>
    <div class="nav-group">
      <a class="nav-label">Análisis</a>
      <ul class="nav-sidebar">
        <li><a href="/analisis/ejecutivo" class="nav-link"><i class="ri-dashboard-line"></i><span>Dashboard Ejecutivo</span></a></li>
        <li><span class="nav-group-sub">Morbilidad</span></li>
        <li><a href="/analisis/atenciones" class="nav-link"><i class="ri-stethoscope-line"></i><span>Atenciones</span></a></li>
      </ul>
    </div>
    <div class="nav-group">
      <a class="nav-label">Administración</a>
      <ul class="nav-sidebar">
        <li><a href="/admin/roles" class="nav-link"><i class="ri-shield-user-line"></i><span>Roles</span></a></li>
      </ul>
    </div>
  </div>
  <div class="sidebar-footer">
    <div class="sidebar-footer-top">
      <img src="img/avatar.png" alt="avatar">
      <h6><a href="#" title="ROL DEL USUARIO">Nombre del usuario</a></h6>
      <a href="#" class="toggle" id="sidebarFooterMenu"><i class="ri-arrow-down-s-line"></i></a>
    </div>
    <div class="sidebar-footer-menu">
      <form action="/logout" method="post"><a href="#" onclick="this.closest('form').submit();return false;"><i class="ri-logout-box-r-line"></i> Cerrar sesión</a></form>
    </div>
  </div>
</aside>

<header class="header-main">
  <a href="#" class="menu-link" id="menuSidebar"><i class="ri-menu-2-fill"></i></a>
  <form class="form-search" role="search" action="/nss" method="get">
    <input name="nss" class="form-control" placeholder="Buscar por NSS..." aria-label="Buscar por NSS">
    <i class="ri-search-line" role="button" tabindex="0" onclick="this.closest('form').submit()"></i>
  </form>
  <a href="#" class="btn btn-sm btn-outline-primary rounded-pill px-3 d-flex align-items-center gap-1">
    <i class="ri-question-line"></i><span class="d-none d-md-inline">Ayuda</span></a>
  <div class="dropdown">
    <a href="#" class="dropdown-link" data-bs-toggle="dropdown"><i class="ri-notification-3-line"></i></a>
    <div class="dropdown-menu dropdown-menu-end"><div class="px-3 py-4 text-muted text-center">Sin notificaciones por mostrar.</div></div>
  </div>
  <div class="dropdown">
    <a href="#" class="dropdown-link" data-bs-toggle="dropdown"><div class="avatar online"><img src="img/avatar.png" alt="avatar"></div></a>
    <div class="dropdown-menu dropdown-menu-end p-3" style="min-width:230px">
      <h6 class="mb-1 fw-semibold">Nombre del usuario</h6><p class="small text-secondary mb-2">ROL</p><hr>
      <form action="/logout" method="post"><a href="#" onclick="this.closest('form').submit();return false;"><i class="ri-logout-box-r-line"></i> Cerrar sesión</a></form>
    </div>
  </div>
</header>

<main class="main">
  <!-- contenido de la página -->
  <footer class="main-footer">
    <span>&copy; <span>2026</span>. <span>Nombre del sistema</span>.</span>
    <span><a href="https://onestlogistics.com/" target="_blank" rel="noopener">Onest Logistics</a></span>
  </footer>
</main>

<script>
  // Hamburguesa (móvil), grupos plegables y menú del pie del sidebar
  document.getElementById('menuSidebar').onclick = function (e) { e.preventDefault(); document.body.classList.toggle('sidebar-show'); };
  document.querySelectorAll('.nav-label').forEach(function (l) {
    l.addEventListener('click', function () { l.parentElement.classList.toggle('show'); });
  });
  document.getElementById('sidebarFooterMenu').onclick = function (e) {
    e.preventDefault(); document.getElementById('sidebar').classList.toggle('footer-menu-show');
  };
</script>
</body>
```

---

## 8. Lo que no conviene copiar del portal

- **Contraseñas, URLs de servicios, nombres de esquema o configuración del portal**: esta guía es solo visual.
- **`style.min.css` de Dashbyte**: es de licencia pagada. Para usarlo en el demo hay que comprar la licencia.
- **Textos del carrusel sobre historial clínico y citas**: son del portal de salud; en otro sistema se cambian
  por los propios.
- El link «¿Olvidaste tu contraseña?» en el portal **no hace nada** (`javascript:void(0)`): en el demo hay que
  decidir si se implementa o se quita.
