//! Minimal Bevy 0.20 Minesweeper visualizer & Tank/CSP bot demo.
use bevy::{prelude::*, ui_widgets::Activate};
use minesweeper_core::{Board, COVERED, FLAG, solver};

const ROWS: usize = 16;
const COLS: usize = 11;
const MINES: usize = 26;

const PAGE_BG: Color = Color::srgb(0.95, 0.94, 0.92);
const PANEL_BG: Color = Color::srgb(0.89, 0.87, 0.84);
const COVERED_BG: Color = Color::srgb(0.75, 0.75, 0.75);
const OPENED_BG: Color = Color::srgb(0.88, 0.88, 0.88);
const FLAG_BG: Color = Color::srgb(0.97, 0.86, 0.86);
const BOOM_BG: Color = Color::srgb(0.92, 0.25, 0.25);
const BORDER_DARK: Color = Color::srgb(0.45, 0.45, 0.45);
const INK: Color = Color::srgb(0.16, 0.16, 0.16);
const TEAL: Color = Color::srgb(0.08, 0.54, 0.44);

fn digit_color(d: i8) -> Color {
    match d {
        1 => Color::srgb(0.0, 0.0, 0.95),
        2 => Color::srgb(0.0, 0.50, 0.0),
        3 => Color::srgb(0.92, 0.0, 0.0),
        4 => Color::srgb(0.0, 0.0, 0.50),
        5 => Color::srgb(0.50, 0.0, 0.0),
        6 => Color::srgb(0.0, 0.50, 0.50),
        7 => Color::srgb(0.0, 0.0, 0.0),
        8 => Color::srgb(0.48, 0.48, 0.48),
        _ => Color::srgb(0.85, 0.1, 0.1),
    }
}

#[derive(Resource)]
struct Session {
    board: Board,
    hidden_mines: Vec<bool>,
    started: bool,
    won: bool,
    lost: bool,
    running: bool,
    boom_idx: Option<usize>,
    timer: f32,
    seed: u64,
    status: String,
}

impl Session {
    fn new(seed: u64) -> Self {
        Self {
            board: Board {
                rows: ROWS,
                cols: COLS,
                total_mines: Some(MINES),
                cells: vec![COVERED; ROWS * COLS],
            },
            hidden_mines: vec![false; ROWS * COLS],
            started: false,
            won: false,
            lost: false,
            running: false,
            boom_idx: None,
            timer: 0.0,
            seed,
            status: "Space: Play/Pause · R: New Board".into(),
        }
    }

    fn open(&mut self, idx: usize) {
        if self.won || self.lost || self.board.cells[idx] != COVERED {
            return;
        }
        if !self.started {
            self.hidden_mines = Board::generate_grid(ROWS, COLS, MINES, self.seed, idx);
            self.started = true;
        }
        if self.hidden_mines[idx] {
            self.lost = true;
            self.running = false;
            self.boom_idx = Some(idx);
            self.status = "BOOM! Hit a forced guess. Press R.".into();
            return;
        }
        let mut stack = vec![idx];
        while let Some(cur) = stack.pop() {
            if self.board.cells[cur] != COVERED {
                continue;
            }
            let adj = self
                .board
                .neighbors(cur)
                .into_iter()
                .filter(|&nb| self.hidden_mines[nb])
                .count() as i8;
            self.board.cells[cur] = adj;
            if adj == 0 {
                for nb in self.board.neighbors(cur) {
                    if self.board.cells[nb] == COVERED {
                        stack.push(nb);
                    }
                }
            }
        }
        let safe_left = (0..ROWS * COLS)
            .filter(|&i| !self.hidden_mines[i] && self.board.cells[i] < 0)
            .count();
        if safe_left == 0 {
            self.won = true;
            self.running = false;
            self.status = "VICTORY! 0 mistakes.".into();
        }
    }

    fn step_bot(&mut self) {
        if self.won || self.lost {
            self.running = false;
            return;
        }
        let res = solver::solve(&self.board);
        for &m in &res.mines {
            if self.board.cells[m] == COVERED {
                self.board.cells[m] = FLAG;
            }
        }
        for &s in &res.safe {
            self.open(s);
        }
        if res.safe.is_empty() && res.mines.is_empty() {
            if let Some(g) = res.guess {
                self.open(g);
            } else {
                self.running = false;
            }
        }
        if !self.won && !self.lost {
            self.status = format!(
                "{} · safe={} mines={} · {} us",
                res.tier.to_uppercase(),
                res.safe.len(),
                res.mines.len(),
                res.solve_time_us
            );
        }
    }
}

#[derive(Component)]
struct CellTile(usize);

#[derive(Component)]
struct CellLabel(usize);

#[derive(Component)]
struct StatusText;

#[derive(Component, Clone, Copy)]
enum Btn {
    Play,
    Step,
    New,
}

fn main() {
    App::new()
        .insert_resource(ClearColor(PAGE_BG))
        .insert_resource(Session::new(7))
        .add_plugins(DefaultPlugins.set(WindowPlugin {
            primary_window: Some(Window {
                title: "Minesweeper Bot (Rust + Bevy)".into(),
                resolution: (860, 740).into(),
                ..default()
            }),
            ..default()
        }))
        .add_observer(on_btn)
        .add_systems(Startup, setup)
        .add_systems(Update, (keyboard, tick_bot, refresh))
        .run();
}

fn setup(mut commands: Commands) {
    commands.spawn(Camera2d);
    commands
        .spawn(Node {
            width: percent(100),
            height: percent(100),
            flex_direction: FlexDirection::Row,
            align_items: AlignItems::Center,
            justify_content: JustifyContent::Center,
            column_gap: px(28),
            ..default()
        })
        .with_children(|root| {
            root.spawn((
                Node {
                    flex_direction: FlexDirection::Column,
                    border: UiRect::all(px(3)),
                    ..default()
                },
                BorderColor::all(BORDER_DARK),
                BackgroundColor(BORDER_DARK),
            ))
            .with_children(|grid| {
                for r in 0..ROWS {
                    grid.spawn(Node {
                        flex_direction: FlexDirection::Row,
                        ..default()
                    })
                    .with_children(|row| {
                        for c in 0..COLS {
                            let idx = r * COLS + c;
                            row.spawn((
                                CellTile(idx),
                                Node {
                                    width: px(38),
                                    height: px(38),
                                    align_items: AlignItems::Center,
                                    justify_content: JustifyContent::Center,
                                    border: UiRect::all(px(1)),
                                    ..default()
                                },
                                BorderColor::all(BORDER_DARK),
                                BackgroundColor(COVERED_BG),
                            ))
                            .with_children(|cell| {
                                cell.spawn((
                                    CellLabel(idx),
                                    Text::new(""),
                                    TextFont {
                                        font_size: FontSize::Px(20.0),
                                        ..default()
                                    },
                                    TextColor(INK),
                                ));
                            });
                        }
                    });
                }
            });

            root.spawn(Node {
                width: px(280),
                flex_direction: FlexDirection::Column,
                row_gap: px(12),
                ..default()
            })
            .with_children(|side| {
                side.spawn((
                    Text::new("MINESWEEPER BOT"),
                    TextFont {
                        font_size: FontSize::Px(24.0),
                        ..default()
                    },
                    TextColor(INK),
                ));
                side.spawn((
                    Node {
                        width: percent(100),
                        padding: UiRect::all(px(12)),
                        border: UiRect::all(px(1)),
                        border_radius: BorderRadius::all(px(10)),
                        ..default()
                    },
                    BorderColor::all(BORDER_DARK),
                    BackgroundColor(Color::WHITE),
                ))
                .with_children(|box_| {
                    box_.spawn((
                        StatusText,
                        Text::new("Ready"),
                        TextFont {
                            font_size: FontSize::Px(13.0),
                            ..default()
                        },
                        TextColor(TEAL),
                    ));
                });

                for (btn, label) in [
                    (Btn::Play, "Play / Pause (Space)"),
                    (Btn::Step, "Step Bot (S)"),
                    (Btn::New, "New Board (R)"),
                ] {
                    side.spawn((
                        bevy::ui_widgets::Button,
                        btn,
                        Node {
                            width: percent(100),
                            height: px(42),
                            align_items: AlignItems::Center,
                            justify_content: JustifyContent::Center,
                            border: UiRect::all(px(1)),
                            border_radius: BorderRadius::all(px(8)),
                            ..default()
                        },
                        BorderColor::all(BORDER_DARK),
                        BackgroundColor(PANEL_BG),
                    ))
                    .with_children(|b| {
                        b.spawn((
                            Text::new(label),
                            TextFont {
                                font_size: FontSize::Px(14.0),
                                ..default()
                            },
                            TextColor(INK),
                        ));
                    });
                }
            });
        });
}

fn on_btn(event: On<Activate>, q: Query<&Btn>, mut s: ResMut<Session>) {
    if let Ok(&b) = q.get(event.entity) {
        match b {
            Btn::Play => s.running = !s.running,
            Btn::Step => s.step_bot(),
            Btn::New => {
                let next = s.seed + 1;
                *s = Session::new(next);
            }
        }
    }
}

fn keyboard(keys: Res<ButtonInput<KeyCode>>, mut s: ResMut<Session>) {
    if keys.just_pressed(KeyCode::Space) {
        s.running = !s.running;
    }
    if keys.just_pressed(KeyCode::KeyS) {
        s.step_bot();
    }
    if keys.just_pressed(KeyCode::KeyR) {
        let next = s.seed + 1;
        *s = Session::new(next);
    }
}

fn tick_bot(time: Res<Time>, mut s: ResMut<Session>) {
    if !s.running {
        return;
    }
    s.timer += time.delta_secs();
    if s.timer >= 0.14 {
        s.timer = 0.0;
        s.step_bot();
    }
}

fn refresh(
    s: Res<Session>,
    mut tiles: Query<(&CellTile, &mut BackgroundColor)>,
    mut labels: Query<(&CellLabel, &mut Text, &mut TextColor)>,
    mut status: Query<&mut Text, (With<StatusText>, Without<CellLabel>)>,
) {
    for (ct, mut bg) in &mut tiles {
        let v = s.board.cells[ct.0];
        bg.0 = if s.boom_idx == Some(ct.0) {
            BOOM_BG
        } else if v == FLAG {
            FLAG_BG
        } else if v == COVERED {
            COVERED_BG
        } else {
            OPENED_BG
        };
    }
    for (cl, mut t, mut tc) in &mut labels {
        let v = s.board.cells[cl.0];
        let next = if s.boom_idx == Some(cl.0) {
            "*".to_string()
        } else if v == FLAG {
            "F".to_string()
        } else if v > 0 {
            v.to_string()
        } else {
            String::new()
        };
        if t.0 != next {
            t.0 = next;
        }
        tc.0 = digit_color(v);
    }
    for mut t in &mut status {
        if t.0 != s.status {
            t.0 = s.status.clone();
        }
    }
}
