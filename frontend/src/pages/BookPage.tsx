import { useQuery } from '@tanstack/react-query';
import { Box, LinearProgress, Link, List, ListItem, ListItemIcon, ListItemText, Paper, Typography } from '@mui/material';
import ArticleOutlined from '@mui/icons-material/ArticleOutlined';
import { BASE, http } from '../api/client';
import { SideNav } from '../components/SideNav';

interface DocFile {
  name: string;
  size: number;
  modified: number;
}
interface Docs {
  folder: string;
  /** Signed base link to the folder, relative to the app (api/public/media/dir/…/). */
  base: string;
  files: DocFile[];
}

const size = (n: number) => (n >= 1 << 20 ? `${(n / (1 << 20)).toFixed(1)} MB` : `${Math.max(1, Math.round(n / 1024))} KB`);

/**
 * The book folder (setting docs.folder): each file opens in a new tab through a signed link, so
 * the reading index's links into the book keep working there.
 */
export function BookPage() {
  const { data, isLoading } = useQuery({
    queryKey: ['docs'],
    queryFn: async () => (await http.get<Docs>('/docs')).data,
    staleTime: 60 * 60 * 1000,
  });
  // HTML first (what is read in the browser), then the rest.
  const files = [...(data?.files ?? [])].sort(
    (a, b) => Number(!/\.html?$/i.test(a.name)) - Number(!/\.html?$/i.test(b.name)) || a.name.localeCompare(b.name),
  );
  return (
    <Box sx={{ display: 'flex', height: '100vh', overflow: 'hidden' }}>
      <SideNav />
      <Box sx={{ flex: 1, overflow: 'auto', p: 4 }}>
        <Typography variant="h4" sx={{ fontWeight: 700, mb: 1 }}>
          Book
        </Typography>
        {isLoading && <LinearProgress />}
        {data && !data.base && (
          <Typography color="text.secondary">
            {data.folder ? `Folder not found: ${data.folder}` : 'No book folder is set (setting docs.folder).'}
          </Typography>
        )}
        {data?.base && (
          <Paper variant="outlined" sx={{ maxWidth: 720 }}>
            <List dense>
              {files.map((f) => (
                <ListItem key={f.name}>
                  <ListItemIcon sx={{ minWidth: 36 }}>
                    <ArticleOutlined fontSize="small" />
                  </ListItemIcon>
                  <ListItemText
                    primary={
                      <Link href={`${BASE}${data.base}${encodeURIComponent(f.name)}`} target="_blank" rel="noopener">
                        {f.name}
                      </Link>
                    }
                    secondary={`${size(f.size)} · ${new Date(f.modified).toLocaleString()}`}
                  />
                </ListItem>
              ))}
            </List>
          </Paper>
        )}
        {data?.folder && (
          <Typography variant="caption" color="text.secondary" sx={{ display: 'block', mt: 1 }}>
            {data.folder}
          </Typography>
        )}
      </Box>
    </Box>
  );
}
