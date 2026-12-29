-- Canais do YouTube que a pessoa escolheu não ver na aba de notícias. Vazio = vê todos.
ALTER TABLE users ADD COLUMN hidden_video_channels VARCHAR(500) DEFAULT '' NOT NULL;
